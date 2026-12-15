package com.chua.starter.common.support.api.policy;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.starter.common.support.api.hotupdate.HotUpdateConfigAsset;
import com.chua.starter.common.support.api.hotupdate.HotUpdateConfigParser;
import com.chua.starter.common.support.api.hotupdate.HotUpdateState;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 策略域解析转化器（SPI {@code policy}）：把保存入参归一成资源，
 * 并复用 {@link PolicyCenter#validate} 的模块校验，不另写一套校验规则。
 *
 * <p>只做归一与校验，不落盘、不应用——落盘与应用仍归 PolicyCenter.save。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Spi("policy")
public class PolicyHotUpdateParser implements HotUpdateConfigParser {

    /**
     * SPI 名。
     */
    public static final String SPI_NAME = "policy";

    private final PolicyCenter center;

    /**
     * 构造。
     *
     * @param center 策略中心门户
     */
    public PolicyHotUpdateParser(PolicyCenter center) {
        this.center = center;
    }

    @Override
    public HotUpdateConfigAsset parse(String assetId, Map<String, Object> raw, String traceId) {
        Map<String, Object> normalized = new LinkedHashMap<>();
        if (raw != null) {
            raw.forEach((k, v) -> normalized.put(k,
                    v instanceof String s ? PolicyCenter.normalize(s) : v));
        }
        return new HotUpdateConfigAsset(assetId, normalized, "save", traceId);
    }

    @Override
    public HotUpdateState validate(HotUpdateConfigAsset asset) {
        String module = moduleOf(asset.assetId());
        if (module.isBlank()) {
            return HotUpdateState.failed(asset.assetId(), "validate",
                    "资源标识缺模块键: " + asset.assetId(), asset.traceId());
        }
        PolicyValidationResult result = center.validateModule(module, asset.values());
        return result.valid()
                ? HotUpdateState.done(asset.assetId(), asset.traceId())
                : HotUpdateState.failed(asset.assetId(), "validate", result.message(), asset.traceId());
    }

    private static String moduleOf(String assetId) {
        if (assetId == null || assetId.isBlank()) {
            return "";
        }
        int colon = assetId.indexOf(':');
        return colon > 0 ? assetId.substring(0, colon) : assetId;
    }
}
