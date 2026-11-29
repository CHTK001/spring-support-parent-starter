package com.chua.starter.ai.support.security;

import java.util.function.Function;

/**
 * AI 协议网关统一凭证提取，供主端口和独立服务实例共用。
 *
 * @author CH
 * @since 4.0.0.51
 */
public final class AiGatewayCredential {

    private AiGatewayCredential() {
    }

    /**
     * 按 Bearer、Gemini、Claude 的顺序提取凭证。
     * 已提供 Bearer 时不回退到其它 Key，避免一次请求的身份与权限归属不一致。
     *
     * @param headers 请求头读取函数
     * @return 去除首尾空白的凭证，无有效内容时返回 null
     */
    public static String extract(Function<String, String> headers) {
        String authorization = headers.apply("Authorization");
        if (authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return normalized(authorization.substring(7));
        }
        String token = normalized(headers.apply("x-goog-api-key"));
        return token != null ? token : normalized(headers.apply("x-api-key"));
    }

    /**
     * 将空凭证统一为 null。
     *
     * @param token 原始凭证
     * @return 规范化的凭证
     */
    private static String normalized(String token) {
        return token == null || token.isBlank() ? null : token.trim();
    }
}
