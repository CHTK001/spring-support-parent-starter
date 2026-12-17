package com.chua.starter.common.support.engine;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.lang.datasource.kv.KvEngine;
import com.chua.common.support.lang.datasource.meta.SearchEngine;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.task.idempotent.DefaultIdempotentProvider;
import com.chua.common.support.task.idempotent.IdempotentFlow;
import com.chua.common.support.task.idempotent.IdempotentOptions;
import com.chua.common.support.task.idempotent.IdempotentProvider;
import com.chua.common.support.task.idempotent.IdempotentResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 能力门户：四个通用门户的 SPI 目录与幂等执行验证。
 *
 * <p>只读目录 + 一个可复现的验证端点。验证用的幂等键按请求生成，执行后立即释放，
 * 不在业务键空间留下记录；不读写任何业务表。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RestController
@RequestMapping("/v2/engine")
public class EngineCatalogController {

    /** 验证用幂等场景名 */
    private static final String VERIFY_SCENE = "engine-verify";

    /** 验证用记录有效期 */
    private static final Duration VERIFY_TTL = Duration.ofMinutes(1);

    /** 超时验证的动作耗时 */
    private static final long SLOW_MILLIS = 80L;

    /**
     * 门户目录：KvEngine / SearchEngine / IdempotentProvider 的已注册实现与能力位。
     *
     * @return 门户目录
     */
    @GetMapping("/catalog")
    public ReturnResult<List<PortalEntry>> catalog() {
        List<PortalEntry> entries = new ArrayList<>();
        entries.add(portal("kv", "键值引擎", KvEngine.class));
        entries.add(portal("search", "搜索引擎", SearchEngine.class));
        entries.add(portal("idempotent", "幂等提供者", IdempotentProvider.class));
        return ReturnResult.success(entries);
    }

    /**
     * 幂等执行验证：真实跑一次幂等流，返回可核对的状态事实。
     *
     * @param provider 提供者模式（memory / lock / kv）
     * @param mode     验证场景（success / duplicate / failure / timeout）
     * @return 执行事实
     */
    @PostMapping("/idempotent/verify")
    public ReturnResult<IdempotentVerifyResult> verifyIdempotent(
            @RequestParam(required = false, defaultValue = "memory") String provider,
            @RequestParam(required = false, defaultValue = "success") String mode) {
        DefaultIdempotentProvider target;
        try {
            target = buildProvider(provider);
        } catch (IllegalArgumentException error) {
            return ReturnResult.error(error.getMessage());
        }
        String scene = VERIFY_SCENE;
        IdempotentFlow flow = IdempotentFlow.of(scene).ttl(VERIFY_TTL).provider(target);
        String key = "probe-" + System.nanoTime();
        String flowKey = scene + ":" + key;
        AtomicInteger runs = new AtomicInteger();
        long started = System.nanoTime();
        try {
            IdempotentResult<String> result = executeByMode(flow, key, mode, runs);
            boolean processed = flow.isProcessed(key);
            return ReturnResult.success(new IdempotentVerifyResult(
                    provider,
                    mode,
                    result == null ? "UNKNOWN" : result.status().name(),
                    processed,
                    result == null ? 0 : result.attempts(),
                    result == null ? 0L : result.elapsed().toMillis(),
                    result == null ? null : result.value(),
                    result == null ? null : result.message(),
                    runs.get(),
                    target.supportsTokenFencing(),
                    target.getType()));
        } catch (IllegalArgumentException error) {
            return ReturnResult.error(error.getMessage());
        } catch (Exception error) {
            log.warn("[engine] 幂等验证失败 provider={} mode={}", provider, mode, error);
            return ReturnResult.error("验证失败: " + error.getClass().getSimpleName());
        } finally {
            // 验证键不属于业务数据，执行完立即释放，避免污染幂等键空间
            target.release(flowKey);
            long cost = Duration.ofNanos(System.nanoTime() - started).toMillis();
            log.info("[engine] 幂等验证 provider={} mode={} runs={} cost={}ms", provider, mode, runs.get(), cost);
        }
    }

    /**
     * 按场景执行一次。
     */
    private IdempotentResult<String> executeByMode(IdempotentFlow flow, String key, String mode, AtomicInteger runs) {
        IdempotentOptions single = new IdempotentOptions(null, 1, Duration.ZERO, true, false);
        switch (mode) {
            case "success":
                return flow.executeResult(key, single, () -> {
                    runs.incrementAndGet();
                    return "OK";
                });
            case "duplicate":
                flow.executeResult(key, single, () -> {
                    runs.incrementAndGet();
                    return "OK";
                });
                return flow.executeResult(key, single, () -> {
                    runs.incrementAndGet();
                    return "DUPLICATE-RUN";
                });
            case "failure":
                return flow.executeResult(key, single, () -> {
                    runs.incrementAndGet();
                    throw new IllegalStateException("probe failure");
                });
            case "timeout":
                IdempotentOptions slow = new IdempotentOptions(Duration.ofMillis(20), 1, Duration.ZERO, true, false);
                return flow.executeResult(key, slow, () -> {
                    runs.incrementAndGet();
                    try {
                        Thread.sleep(SLOW_MILLIS);
                    } catch (InterruptedException error) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException("probe interrupted", error);
                    }
                    return "SLOW";
                });
            default:
                throw new IllegalArgumentException("不支持的验证场景: " + mode
                        + "（支持 success / duplicate / failure / timeout）");
        }
    }

    /**
     * 构建指定模式的幂等提供者。
     */
    private DefaultIdempotentProvider buildProvider(String provider) {
        String mode = provider == null || provider.isBlank() ? "memory" : provider.trim().toLowerCase(java.util.Locale.ROOT);
        DefaultIdempotentProvider result = DefaultIdempotentProvider.of(VERIFY_SCENE);
        switch (mode) {
            case "memory":
            case "default":
                return result;
            case "lock":
                return result.lock("object", 500L).strictLock(false);
            case "kv":
                return result.kv("");
            default:
                throw new IllegalArgumentException("不支持的提供者模式: " + provider + "（支持 memory / lock / kv）");
        }
    }

    /**
     * 收集一个门户的实现清单。
     */
    private <T> PortalEntry portal(String key, String title, Class<T> type) {
        List<Implementation> implementations = new ArrayList<>();
        try {
            ServiceProvider<T> provider = ServiceProvider.of(type);
            List<String> names = new ArrayList<>(provider.getExtensions());
            Collections.sort(names);
            for (String name : names) {
                implementations.add(implementation(type, name));
            }
        } catch (Exception error) {
            log.warn("[engine] 门户目录解析失败: {}", type.getName(), error);
        }
        return new PortalEntry(key, title, type.getName(), implementations);
    }

    /**
     * 描述单个实现：类型与能力位尽可能按实例读取，取不到实例时只报名称。
     */
    private <T> Implementation implementation(Class<T> type, String name) {
        String implType = "-";
        List<String> capabilities = new ArrayList<>();
        T instance = null;
        try {
            instance = ServiceProvider.of(type).getExtension(name);
        } catch (Exception ignored) {
            // 需要构造参数的实现取不到实例属正常，能力位留空
        }
        if (instance != null) {
            implType = instance.getClass().getName();
            if (instance instanceof KvEngine kv) {
                if (kv.supportsCompareAndSet()) {
                    capabilities.add("CAS");
                }
                if (kv.supportsTtl()) {
                    capabilities.add("TTL");
                }
            }
            if (instance instanceof IdempotentProvider idempotent) {
                capabilities.add("type=" + idempotent.getType());
                if (idempotent.supportsTokenFencing()) {
                    capabilities.add("token-fencing");
                }
            }
        }
        return new Implementation(name, implType, capabilities);
    }

    /**
     * 一个门户的目录。
     *
     * @param portal          门户标识
     * @param title           门户名称
     * @param interfaceName   接口全限定名
     * @param implementations 已注册实现
     */
    public record PortalEntry(String portal,
                              String title,
                              String interfaceName,
                              List<Implementation> implementations) {
    }

    /**
     * 单个实现。
     *
     * @param name         注册名
     * @param type         实现类全限定名，未知时为 "-"
     * @param capabilities 能力位
     */
    public record Implementation(String name, String type, List<String> capabilities) {
    }

    /**
     * 幂等验证结果。
     *
     * @param provider       提供者模式
     * @param mode           验证场景
     * @param status         执行状态
     * @param processed      执行后是否已标记完成
     * @param attempts       实际尝试次数
     * @param elapsedMillis  本次执行耗时
     * @param value          动作返回值
     * @param message        可读说明
     * @param actionRuns     动作实际执行次数
     * @param tokenFencing   提供者是否支持抢占令牌
     * @param providerType   提供者类型
     */
    public record IdempotentVerifyResult(String provider,
                                         String mode,
                                         String status,
                                         boolean processed,
                                         int attempts,
                                         long elapsedMillis,
                                         String value,
                                         String message,
                                         int actionRuns,
                                         boolean tokenFencing,
                                         String providerType) {
    }
}
