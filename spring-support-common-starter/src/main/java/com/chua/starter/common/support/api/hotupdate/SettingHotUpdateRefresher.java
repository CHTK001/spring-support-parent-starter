package com.chua.starter.common.support.api.hotupdate;

import com.chua.common.support.application.GlobalSettingFactory;
import com.chua.common.support.spi.annotations.Spi;
import lombok.extern.slf4j.Slf4j;

/**
 * setting 域热更新刷新器（SPI {@code setting}）：统一收口 setting 的热更新写入。
 *
 * <p>只经 {@link GlobalSettingFactory#set(String, java.util.Map)} 落字段并触发
 * 既有 {@code Upgrade} 自升级链，业务不再直调 {@code Upgrade.upgrade}。
 * 资源标识约定：
 * <ul>
 *   <li>{@code setting:<group>} —— 整组刷新（如 {@code setting:config}）；</li>
 *   <li>{@code setting:<group>:<key>} —— 单键刷新（values 只取该键）。</li>
 * </ul>
 * 值为空串/缺失的键不写（回落 YAML/默认），与策略中心「删键回默认」同口径。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Spi("setting")
@Slf4j
public class SettingHotUpdateRefresher implements HotUpdateRefresher {

    /**
     * SPI 名（索引与按名取用共用）。
     */
    public static final String SPI_NAME = "setting";

    /**
     * 资源标识前缀。
     */
    public static final String PREFIX = "setting:";

    @Override
    public boolean supports(String assetId) {
        return assetId != null && assetId.startsWith(PREFIX);
    }

    @Override
    public HotUpdateState refresh(HotUpdateConfigAsset asset) {
        String[] parts = asset.assetId().substring(PREFIX.length()).split(":", 2);
        String group = parts[0];
        String singleKey = parts.length > 1 ? parts[1] : null;
        GlobalSettingFactory factory = GlobalSettingFactory.getInstance();
        if (singleKey != null && !singleKey.isBlank()) {
            Object value = asset.values().get(singleKey);
            if (value == null) {
                return HotUpdateState.failed(asset.assetId(), "refresh",
                        "setting 单键资源缺值: " + singleKey, asset.traceId());
            }
            factory.set(group, singleKey, value);
        } else {
            java.util.Map<String, Object> params = new java.util.LinkedHashMap<>();
            asset.values().forEach((k, v) -> {
                if (v != null && !"".equals(String.valueOf(v))) {
                    params.put(k, v);
                }
            });
            if (params.isEmpty()) {
                return HotUpdateState.done(asset.assetId(), asset.traceId());
            }
            factory.set(group, params);
        }
        log.info("[hotupdate:setting] 已刷新 {} trace={} keys={}",
                asset.assetId(), asset.traceId(), asset.values().keySet());
        return HotUpdateState.done(asset.assetId(), asset.traceId());
    }
}
