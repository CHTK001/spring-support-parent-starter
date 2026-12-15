package com.chua.starter.common.support.api.hotupdate;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.starter.common.support.api.policy.PolicyTraceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

/**
 * 通用热更新编排门面：load → parse → validate → refresh 一条线。
 *
 * <p>各业务只经本门面触发热更新，不再各自直调 {@code GlobalSettingFactory.set}
 * 或 {@code Upgrade.upgrade}。编排步骤：
 * <ol>
 *   <li>{@link HotUpdateLoaderInitializer}（SPI {@code hotupdate-loader}）：首次载入对齐；</li>
 *   <li>{@link HotUpdateConfigParser}（SPI {@code hotupdate-parser}）：归一与校验；</li>
 *   <li>{@link HotUpdateRefresher}（SPI {@code hotupdate-refresher}）：按名路由到业务刷新器落运行时。</li>
 * </ol>
 * 任一步失败如实回 {@link HotUpdateState}（带 traceId），不静默吞、不伪装已生效。
 * 三 SPI 未装配时门面回落到注册表直查（{@link #registerRefresher}），
 * 仍无匹配则回失败状态点名 assetId。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class HotUpdateFlow {

    private static final Logger log = LoggerFactory.getLogger(HotUpdateFlow.class);

    private final java.util.concurrent.CopyOnWriteArrayList<HotUpdateRefresher> refreshers =
            new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile HotUpdateLoaderInitializer loader;
    private volatile HotUpdateConfigParser parser;

    /**
     * 注册刷新器（容器装配与测试共用；同 supports 命中时后注册优先）。
     *
     * @param refresher 刷新器（null 跳过）
     */
    public void registerRefresher(HotUpdateRefresher refresher) {
        if (refresher != null) {
            refreshers.add(0, refresher);
        }
    }

    /**
     * 设置加载初始化器（可空：空则跳过 load 阶段直接用传入资源）。
     *
     * @param loader 加载初始化器
     */
    public void setLoader(HotUpdateLoaderInitializer loader) {
        this.loader = loader;
    }

    /**
     * 设置解析转化器（可空：空则透传原始资源并走默认校验放行）。
     *
     * @param parser 解析转化器
     */
    public void setParser(HotUpdateConfigParser parser) {
        this.parser = parser;
    }

    /**
     * 执行一次完整热更新：load → parse → validate → refresh。
     *
     * @param assetId 更新资源标识
     * @param raw     原始键值
     * @param traceId 串联标识（空则现取现生成，经 MDC 透传全链）
     * @return 终态（done / pendingRestart / failed，带 traceId）
     */
    public HotUpdateState run(String assetId, Map<String, Object> raw, String traceId) {
        String trace = traceId == null || traceId.isBlank()
                ? PolicyTraceContext.current(null) : traceId.trim();
        PolicyTraceContext.bind(trace);
        try {
            // load：初始化器对齐快照（无初始化器时直接用 raw）
            HotUpdateLoaderInitializer init = loaderOrSpi();
            HotUpdateConfigAsset loaded = init != null
                    ? init.init(assetId)
                    : new HotUpdateConfigAsset(assetId, Map.of(), "load", trace);
            // parse：归一
            HotUpdateConfigParser p = parserOrSpi();
            HotUpdateConfigAsset parsed = p != null
                    ? p.parse(assetId, raw == null ? Map.of() : raw, trace)
                    : new HotUpdateConfigAsset(assetId, raw, loaded.source(), trace);
            // validate：只判合法性
            HotUpdateState check = p != null
                    ? p.validate(parsed)
                    : new HotUpdateState(assetId, "validate", true, false, "校验通过", trace);
            if (!check.applied()) {
                log.warn("[hotupdate] {} 校验拒绝 trace={}: {}", assetId, trace, check.message());
                return HotUpdateState.failed(assetId, "validate", check.message(), trace);
            }
            log.info("[hotupdate] {} 校验通过 trace={} keys={}",
                    assetId, trace, parsed.values().keySet());
            // refresh：按名路由刷新器
            HotUpdateRefresher target = findRefresher(assetId);
            if (target == null) {
                return HotUpdateState.failed(assetId, "refresh",
                        "未找到热更新刷新器: " + assetId, trace);
            }
            HotUpdateState refreshed = target.refresh(parsed);
            log.info("[hotupdate] {} 刷新完成 trace={} phase={} applied={} restart={}",
                    assetId, trace, refreshed.phase(), refreshed.applied(), refreshed.requiresRestart());
            return refreshed.traceId() == null || refreshed.traceId().isBlank()
                    ? new HotUpdateState(refreshed.assetId(), refreshed.phase(), refreshed.applied(),
                    refreshed.requiresRestart(), refreshed.message(), trace)
                    : refreshed;
        } catch (RuntimeException e) {
            log.warn("[hotupdate] {} 热更新失败 trace={}: {}", assetId, trace, e.getMessage());
            return HotUpdateState.failed(assetId, "failed", e.getMessage(), trace);
        } finally {
            PolicyTraceContext.unbind();
        }
    }

    private HotUpdateLoaderInitializer loaderOrSpi() {
        HotUpdateLoaderInitializer current = loader;
        if (current != null) {
            return current;
        }
        try {
            return ServiceProvider.of(HotUpdateLoaderInitializer.class)
                    .getExtension(HotUpdateLoaderInitializer.SPI_NAME);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private HotUpdateConfigParser parserOrSpi() {
        HotUpdateConfigParser current = parser;
        if (current != null) {
            return current;
        }
        try {
            return ServiceProvider.of(HotUpdateConfigParser.class)
                    .getExtension(HotUpdateConfigParser.SPI_NAME);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private HotUpdateRefresher findRefresher(String assetId) {
        for (HotUpdateRefresher refresher : refreshers) {
            if (refresher.supports(assetId)) {
                return refresher;
            }
        }
        try {
            for (String name : ServiceProvider.of(HotUpdateRefresher.class).getExtensions()) {
                HotUpdateRefresher refresher = ServiceProvider.of(HotUpdateRefresher.class)
                        .getExtension(name);
                if (refresher != null && refresher.supports(assetId)) {
                    return refresher;
                }
            }
        } catch (RuntimeException ignored) {
            // SPI 目录不可用不拖垮热更新：已注册表未命中即如实失败
        }
        return null;
    }
}
