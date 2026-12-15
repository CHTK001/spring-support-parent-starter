package com.chua.starter.common.support.api.policy;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.starter.common.support.api.hotupdate.HotUpdateConfigAsset;
import com.chua.starter.common.support.api.hotupdate.HotUpdateRefresher;
import com.chua.starter.common.support.api.hotupdate.HotUpdateState;

import java.util.Map;

/**
 * 策略域刷新器（SPI {@code policy}）：把已校验资源逐键写回
 * {@link PolicyCenter#save}（含校验、落盘、应用、审计、事件一整条既有链）。
 *
 * <p>资源标识约定 {@code policy:<module>}；整模块逐键保存，
 * 任一键失败整批回失败并点名首个失败键（与控制器逐键回执同口径由上层拼装）。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Spi("policy")
public class PolicyHotUpdateRefresher implements HotUpdateRefresher {

    /**
     * SPI 名。
     */
    public static final String SPI_NAME = "policy";

    /**
     * 资源标识前缀。
     */
    public static final String PREFIX = "policy:";

    private final PolicyCenter center;

    /**
     * 构造。
     *
     * @param center 策略中心门户
     */
    public PolicyHotUpdateRefresher(PolicyCenter center) {
        this.center = center;
    }

    @Override
    public boolean supports(String assetId) {
        return assetId != null && assetId.startsWith(PREFIX);
    }

    @Override
    public HotUpdateState refresh(HotUpdateConfigAsset asset) {
        String module = asset.assetId().substring(PREFIX.length());
        if (module.isBlank()) {
            return HotUpdateState.failed(asset.assetId(), "refresh",
                    "资源标识缺模块键: " + asset.assetId(), asset.traceId());
        }
        boolean anyRestart = false;
        for (Map.Entry<String, Object> entry : asset.values().entrySet()) {
            PolicyApplyResult one = center.save(module, entry.getKey(), entry.getValue(), null, "");
            if (!one.applied() && !one.requiresRestart()) {
                return HotUpdateState.failed(asset.assetId(), "refresh",
                        "键 " + entry.getKey() + ": " + one.message(), asset.traceId());
            }
            anyRestart |= one.requiresRestart();
        }
        return anyRestart
                ? HotUpdateState.pendingRestart(asset.assetId(), "已保存，需重启生效", asset.traceId())
                : HotUpdateState.done(asset.assetId(), asset.traceId());
    }
}
