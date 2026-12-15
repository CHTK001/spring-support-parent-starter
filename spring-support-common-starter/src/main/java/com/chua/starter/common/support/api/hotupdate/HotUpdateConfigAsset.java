package com.chua.starter.common.support.api.hotupdate;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 热更新配置资源（瘦身载体）：待解析/待刷新的配置快照。
 *
 * <p>{@code values} 是键 → 值（已按字符串/布尔/数字归一，列表为逗号分隔文本）；
 * {@code source} 记来源（{@code save} / {@code startup} / {@code manual} / {@code file-watch}），
 * 供刷新器区分触发口径。构造做防御拷贝，外部改原 map 不回污染本快照。</p>
 *
 * @param assetId 更新资源标识（模块键或 {@code module:key} 细粒度标识）
 * @param values  配置键值快照（不可变视图）
 * @param source  来源
 * @param traceId 串联标识（可空）
 * @author CH
 * @since 4.0.0.52
 */
public record HotUpdateConfigAsset(
        String assetId,
        Map<String, Object> values,
        String source,
        String traceId) {

    /**
     * 紧凑构造：values 做 LinkedHashMap 防御拷贝并包装不可变。
     */
    public HotUpdateConfigAsset {
        assetId = assetId == null ? "" : assetId;
        Map<String, Object> copy = new LinkedHashMap<>();
        if (values != null) {
            copy.putAll(values);
        }
        values = java.util.Collections.unmodifiableMap(copy);
        source = source == null || source.isBlank() ? "save" : source;
    }

    /**
     * 单键资源。
     *
     * @param assetId 更新资源标识
     * @param key     配置键
     * @param value   值
     * @param source  来源
     * @param traceId 串联标识（可空）
     * @return 单键资源
     */
    public static HotUpdateConfigAsset single(String assetId, String key, Object value,
                                              String source, String traceId) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(key, value);
        return new HotUpdateConfigAsset(assetId, values, source, traceId);
    }
}
