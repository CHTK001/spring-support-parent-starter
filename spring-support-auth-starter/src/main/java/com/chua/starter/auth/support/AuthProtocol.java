package com.chua.starter.auth.support;

import java.util.Locale;

/**
 * 认证协议类型。
 *
 * @author CH
 * @since 4.0.0.61
 */
public enum AuthProtocol {

    /**
     * 出站 AK/SK 签名（每请求签名，无登录态）。
     */
    AK_SK,

    /**
     * OAuth2（授权码 / client_credentials / 刷新 / 撤销 / 登出）。
     */
    OAUTH2,

    /**
     * OpenID Connect（OAuth2 + discovery + id_token 校验）。
     */
    OIDC,

    /**
     * JWT Bearer（携带或校验）。
     */
    JWT,

    /**
     * CAS（ticket 校验 / 登出）。
     */
    CAS,

    /**
     * SAML 2.0（SP 发起登录 / Assertion 消费 / 登出）。
     */
    SAML;

    /**
     * 解析协议名（大小写与连字符不敏感）。
     *
     * @param value 名称，如 {@code oauth2} / {@code openid} / {@code cas}
     * @return 协议；无法识别返回 null
     */
    public static AuthProtocol parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(" ", "_");
        if ("OPENID".equals(normalized) || "OPENIDCONNECT".equals(normalized) || "OIDC".equals(normalized)) {
            return OIDC;
        }
        if ("AKSK".equals(normalized) || "AK_SK".equals(normalized) || "SIGN".equals(normalized)) {
            return AK_SK;
        }
        for (AuthProtocol protocol : values()) {
            if (protocol.name().equals(normalized)) {
                return protocol;
            }
        }
        return null;
    }
}
