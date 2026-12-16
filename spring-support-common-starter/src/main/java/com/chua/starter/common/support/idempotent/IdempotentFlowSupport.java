package com.chua.starter.common.support.idempotent;

import com.chua.common.support.concurrent.lock.LockProvider;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.task.idempotent.DefaultIdempotentProvider;
import com.chua.common.support.task.idempotent.IdempotentFlow;
import com.chua.common.support.task.idempotent.IdempotentProvider;
import lombok.extern.slf4j.Slf4j;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * 幂等门户装配（配置化 provider / 锁类型 + SPI 名称校验）。
 *
 * <p>解决三件事：</p>
 * <ol>
 *   <li><b>不写死提供者</b>：{@code provider} 与 {@code lockType} 都来自 {@link IdempotentProperties}，
 *       单机可 {@code object}、分布式可 {@code redis}；</li>
 *   <li><b>名称先校验</b>：配置了不存在的 SPI 名时在装配期就抛出可读错误（附已注册名单），
 *       而不是运行到第一次签到才发现退化；</li>
 *   <li><b>严格模式透传</b>：锁实现缺失时拒绝回落本地对象锁（{@code strictLock}）。</li>
 * </ol>
 *
 * <p>{@code ServiceProvider#getExtensions()} 返回大写名，因此校验一律大小写无关。</p>
 *
 * @since 4.0.0.51
 */
@Slf4j
public final class IdempotentFlowSupport {

    /** IdempotentProvider SPI 支持的模式名（小写基线） */
    private static final Set<String> PROVIDER_MODES = Set.of("lock", "kv", "memory", "default");

    private IdempotentFlowSupport() {
    }

    /**
     * 按配置构建（或复用）指定场景的幂等流。
     *
     * <p>{@code IdempotentFlow.of(scene)} 是进程内单例，重复调用会覆盖提供者配置；
     * 业务模块应在初始化时调用一次并持有返回值。</p>
     *
     * @param scene      场景名（不同业务用不同名，互不影响幂等键空间）
     * @param properties 配置；为 null 时按默认值（lock + object）
     * @return 已装配提供者的幂等流
     */
    public static IdempotentFlow of(String scene, IdempotentProperties properties) {
        IdempotentProperties settings = properties == null ? new IdempotentProperties() : properties;
        String providerName = normalize(settings.getProvider(), "lock");
        if (!PROVIDER_MODES.contains(providerName)) {
            throw new IllegalStateException("不支持的幂等提供者: " + providerName
                    + "，支持: " + new TreeSet<>(PROVIDER_MODES));
        }
        if (!settings.isEnabled()) {
            // 关闭幂等仍要防单实例重复，降级到 memory（不跨实例、不依赖外部组件）
            providerName = "memory";
        }

        DefaultIdempotentProvider provider = DefaultIdempotentProvider.of(scene);
        if ("lock".equals(providerName)) {
            String lockType = normalize(settings.getLockType(), "object");
            requireLockType(lockType, settings.isStrictLock());
            provider.lock(lockType, Math.max(1L, settings.getLockWaitMs()))
                    .strictLock(settings.isStrictLock());
        } else if ("kv".equals(providerName)) {
            String kv = settings.getKv() == null ? "" : settings.getKv().trim();
            requireKvType(kv);
            provider.kv(kv);
        }
        return IdempotentFlow.of(scene).ttl(settings.ttl()).provider(provider);
    }

    /**
     * 装配口径描述（用于启动日志）：{@code provider=lock,lockType=redis,strict=true,ttl=600s}。
     *
     * @param properties 配置
     * @return 可读描述
     */
    public static String describe(IdempotentProperties properties) {
        IdempotentProperties settings = properties == null ? new IdempotentProperties() : properties;
        if (!settings.isEnabled()) {
            return "provider=memory,enabled=false,ttl=" + settings.ttl().toSeconds() + "s";
        }
        String provider = normalize(settings.getProvider(), "lock");
        if ("lock".equals(provider)) {
            return "provider=lock,lockType=" + normalize(settings.getLockType(), "object")
                    + ",strict=" + settings.isStrictLock() + ",ttl=" + settings.ttl().toSeconds() + "s";
        }
        return "provider=" + provider + ",ttl=" + settings.ttl().toSeconds() + "s";
    }

    /**
     * 校验锁类型已注册；不存在时列出已注册名单，避免静默退化。
     *
     * <p>严格模式下直接抛错；非严格模式只告警（保留 LockFlow 回落对象锁的历史行为）。</p>
     *
     * @param lockType 锁 SPI 名
     * @param strict   是否严格模式
     */
    private static void requireLockType(String lockType, boolean strict) {
        Set<String> registered = ServiceProvider.of(LockProvider.class).getExtensions();
        if (containsIgnoreCase(registered, lockType)) {
            return;
        }
        String reason = "未注册的锁实现: " + lockType
                + "（LockProvider SPI 已注册: " + new TreeSet<>(registered)
                + "）；分布式部署请改用 redis 并确保宿主装配 RedissonClient";
        if (strict) {
            throw new IllegalStateException(reason);
        }
        log.warn("[idempotent] {}，已按 strictLock=false 回落本地对象锁（仅单实例有效）", reason);
    }

    /**
     * 校验 KvEngine 名（留空 = 取优先级最高的实现，不校验）。
     *
     * @param kv KvEngine SPI 名，可为空
     */
    private static void requireKvType(String kv) {
        if (kv == null || kv.isBlank()) {
            return;
        }
        Set<String> registered = ServiceProvider.of(
                com.chua.common.support.lang.datasource.kv.KvEngine.class).getExtensions();
        if (!containsIgnoreCase(registered, kv)) {
            throw new IllegalStateException("未注册的 KvEngine: " + kv + "（已注册: " + new TreeSet<>(registered) + "）");
        }
    }

    private static String normalize(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean containsIgnoreCase(Set<String> names, String target) {
        if (names == null || names.isEmpty() || target == null) {
            return false;
        }
        for (String name : names) {
            if (name != null && name.equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 直接按配置取提供者实例（诊断/测试用，不经过 Flow 单例）。
     *
     * @param scene      场景名
     * @param properties 配置
     * @return 提供者实例
     */
    public static IdempotentProvider provider(String scene, IdempotentProperties properties) {
        IdempotentProperties settings = properties == null ? new IdempotentProperties() : properties;
        DefaultIdempotentProvider provider = DefaultIdempotentProvider.of(scene);
        String providerName = normalize(settings.getProvider(), "lock");
        if (!settings.isEnabled()) {
            return provider;
        }
        if ("lock".equals(providerName)) {
            provider.lock(normalize(settings.getLockType(), "object"), Math.max(1L, settings.getLockWaitMs()))
                    .strictLock(settings.isStrictLock());
        } else if ("kv".equals(providerName)) {
            provider.kv(settings.getKv() == null ? "" : settings.getKv().trim());
        }
        return provider;
    }
}
