package com.chua.starter.account.channel.support;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 模型目录读取参数，不向扩展暴露可修改的渠道配置容器。
 * @param platform 平台标识
 * @param baseUrl 基础地址
 * @param credentials 渠道凭证
 * @param auth 认证参数
 * @param proxy 代理地址
 * @param tryFix 是否允许修正目录地址
 * @param extra 扩展配置
 * @param providerId 已保存渠道的标识
 */
public record ChannelModelDirectoryRequest(String platform, String baseUrl, Map<String, Object> credentials,
                                           ChannelDirectoryAuth auth, String proxy, boolean tryFix,
                                           Map<String, Object> extra, String providerId) {

    /** 保留 null 与显式空配置的区别，允许既有配置中的 null 值。 */
    public ChannelModelDirectoryRequest {
        credentials = snapshot(credentials);
        extra = snapshot(extra);
    }

    private static Map<String, Object> snapshot(Map<String, Object> source) {
        return source == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }
}
