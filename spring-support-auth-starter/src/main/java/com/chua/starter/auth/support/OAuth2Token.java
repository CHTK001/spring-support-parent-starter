package com.chua.starter.auth.support;

import java.util.Map;

/**
 * OAuth2 / OIDC 令牌集。
 *
 * @param accessToken  access_token
 * @param refreshToken refresh_token（可空）
 * @param idToken      id_token（OIDC，可空）
 * @param tokenType    token_type，通常 {@code Bearer}
 * @param expiresIn    expires_in（秒），未知为 0
 * @param scope        scope（可空）
 * @param raw          原始响应体（排障用）
 * @author CH
 * @since 4.0.0.61
 */
public record OAuth2Token(String accessToken, String refreshToken, String idToken, String tokenType,
                          long expiresIn, String scope, String raw) {

    /**
     * 紧凑构造器：缺省 tokenType 补 Bearer。
     */
    public OAuth2Token {
        tokenType = tokenType == null || tokenType.isBlank() ? "Bearer" : tokenType;
        expiresIn = Math.max(0, expiresIn);
    }

    /**
     * 从 OAuth2 标准响应映射构造。
     *
     * @param json 响应体
     * @param raw  原始文本
     * @return 令牌；缺 access_token 返回 null
     */
    public static OAuth2Token from(Map<String, Object> json, String raw) {
        if (json == null) {
            return null;
        }
        Object access = json.get("access_token");
        if (access == null || String.valueOf(access).isBlank()) {
            return null;
        }
        long expires = 0;
        Object expiresObj = json.get("expires_in");
        if (expiresObj != null) {
            try {
                expires = Long.parseLong(String.valueOf(expiresObj));
            } catch (NumberFormatException ignored) {
                expires = 0;
            }
        }
        return new OAuth2Token(String.valueOf(access),
                str(json.get("refresh_token")),
                str(json.get("id_token")),
                str(json.get("token_type")),
                expires,
                str(json.get("scope")),
                raw);
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
