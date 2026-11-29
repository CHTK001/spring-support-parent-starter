package com.chua.starter.account.channel.support;

import com.chua.common.support.utils.CollectionUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 渠道管理请求的原始鉴权字段读取，保留历史空白与首密钥语义。 */
public final class ChannelRequestMetadata {

    private ChannelRequestMetadata() {
    }

    /**
     * 从 extra 中读取字符串值。
     * @param extra 扩展信息
     * @param key 字段名
     * @return 原始文本或 null
     */
    public static String extraString(Map<String, Object> extra, String key) {
        if (extra == null) {
            return null;
        }
        Object value = extra.get(key);
        return value == null ? null : value.toString();
    }

    /**
     * 复制自定义请求头，空映射沿用 null 口径。
     * @param extra 扩展信息
     * @return 请求头或 null
     */
    @SuppressWarnings("unchecked")
    public static Map<String, String> extractExtraHeaders(Map<String, Object> extra) {
        if (extra == null) {
            return null;
        }
        Object raw = extra.get("custom_headers");
        if (raw instanceof Map<?, ?> m) {
            Map<String, String> result = new LinkedHashMap<>((Map<String, String>) m);
            return result.isEmpty() ? null : result;
        }
        return null;
    }

    /**
     * 取 api_key 或 api_keys 首项；不裁剪、不拆分或扩展凭据键名。
     * @param credentials 渠道凭据
     * @return 首个非空白密钥或 null
     */
    public static String extractApiKey(Map<String, Object> credentials) {
        if (CollectionUtils.isEmpty(credentials)) {
            return null;
        }
        Object single = credentials.get("api_key");
        if (single instanceof String && !((String) single).isBlank()) {
            return (String) single;
        }
        Object multi = credentials.get("api_keys");
        if (multi instanceof List<?> list && !list.isEmpty()) {
            Object first = list.getFirst();
            if (first instanceof String s && !s.isBlank()) {
                return s;
            }
        }
        return null;
    }
}
