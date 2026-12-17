package com.chua.starter.auth.support;

/**
 * OAuth2 / OIDC 客户端配置。
 *
 * @param authorizationEndpoint 授权端点（登录跳转）
 * @param tokenEndpoint         令牌端点（code 换 token / 刷新）
 * @param userinfoEndpoint      用户信息端点（可空）
 * @param revocationEndpoint    撤销端点（可空，登出时撤销 token）
 * @param endSessionEndpoint    OIDC 结束会话端点（可空，RP-initiated logout）
 * @param clientId              client_id
 * @param clientSecret          client_secret（公共客户端可空）
 * @param redirectUri           回调地址
 * @param scope                 scope，空格分隔
 * @param basicAuth             true 用 HTTP Basic 传凭据，false 走表单
 * @author CH
 * @since 4.0.0.61
 */
public record OAuth2Config(String authorizationEndpoint, String tokenEndpoint, String userinfoEndpoint,
                           String revocationEndpoint, String endSessionEndpoint, String clientId,
                           String clientSecret, String redirectUri, String scope, boolean basicAuth) {

    /**
     * 紧凑构造器：校验必填端点与客户端标识。
     */
    public OAuth2Config {
        if (authorizationEndpoint == null || authorizationEndpoint.isBlank()) {
            throw new IllegalArgumentException("authorizationEndpoint 不能为空");
        }
        if (tokenEndpoint == null || tokenEndpoint.isBlank()) {
            throw new IllegalArgumentException("tokenEndpoint 不能为空");
        }
        if (clientId == null || clientId.isBlank()) {
            throw new IllegalArgumentException("clientId 不能为空");
        }
        scope = scope == null ? "" : scope;
    }
}
