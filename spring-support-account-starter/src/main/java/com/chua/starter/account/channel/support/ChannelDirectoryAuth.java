package com.chua.starter.account.channel.support;

import java.util.Map;

/**
 * 渠道目录请求的鉴权参数。
 * @param scheme 认证方案
 * @param header 认证头覆盖
 * @param prefix 认证值前缀覆盖
 */
public record ChannelDirectoryAuth(String scheme, String header, String prefix) {

    /**
     * 从渠道配置构建鉴权参数。
     * @param scheme 认证方案
     * @param extra 扩展配置
     * @return 鉴权参数
     */
    public static ChannelDirectoryAuth of(String scheme, Map<String, Object> extra) {
        return new ChannelDirectoryAuth(scheme, text(extra, "auth_header"), text(extra, "auth_prefix"));
    }

    /**
     * 从未保存的渠道请求构建鉴权参数。
     * @param body 请求体
     * @return 鉴权参数
     */
    public static ChannelDirectoryAuth ofBody(Map<String, Object> body) {
        return new ChannelDirectoryAuth(text(body, "auth_scheme"), text(body, "auth_header"), text(body, "auth_prefix"));
    }

    /** 空白配置按未配置处理，保留非空前缀中的空格。 */
    private static String text(Map<String, Object> values, String key) {
        Object value = values == null ? null : values.get(key);
        if (value == null) {
            return null;
        }
        String text = value.toString();
        return text.isBlank() ? null : text;
    }
}
