package com.chua.starter.auth.support;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.network.client.ClientResponse;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.network.http.HttpMethod;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;

/**
 * OAuth2 / OIDC 客户端：登录（授权码 + PKCE）、换令牌、刷新、撤销、登出（RP-initiated）、取用户信息。
 *
 * <p>只做协议与 HTTP，不管理本地会话；会话/令牌落库由调用方决定（平台内走 oauth-starter 的令牌体系）。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public class OAuth2Client {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OAuth2Config config;

    /**
     * 构造。
     *
     * @param config 配置
     */
    public OAuth2Client(OAuth2Config config) {
        this.config = Objects.requireNonNull(config, "config");
    }

    /**
     * 构建授权跳转地址（登录入口）。
     *
     * @param state         防 CSRF 的随机串（调用方保存并与回调比对）
     * @param codeChallenge PKCE 的 S256 challenge（可空；公共客户端建议提供）
     * @return 授权地址
     */
    public String authorizationUrl(String state, String codeChallenge) {
        StringBuilder url = new StringBuilder(config.authorizationEndpoint());
        url.append(config.authorizationEndpoint().contains("?") ? '&' : '?')
                .append("response_type=code")
                .append("&client_id=").append(enc(config.clientId()))
                .append("&redirect_uri=").append(enc(config.redirectUri()));
        if (config.scope() != null && !config.scope().isBlank()) {
            url.append("&scope=").append(enc(config.scope()));
        }
        if (state != null) {
            url.append("&state=").append(enc(state));
        }
        if (codeChallenge != null) {
            url.append("&code_challenge=").append(enc(codeChallenge))
                    .append("&code_challenge_method=S256");
        }
        return url.toString();
    }

    /**
     * 生成 PKCE code_verifier（43~128 位 URL 安全随机串）。
     *
     * @return code_verifier
     */
    public static String newCodeVerifier() {
        byte[] bytes = new byte[48];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * 计算 PKCE S256 code_challenge。
     *
     * @param codeVerifier code_verifier
     * @return code_challenge
     */
    public static String codeChallengeS256(String codeVerifier) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(codeVerifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (Exception e) {
            throw new IllegalStateException("计算 PKCE challenge 失败", e);
        }
    }

    /**
     * 授权码换令牌（登录回调）。
     *
     * @param code         授权码
     * @param codeVerifier PKCE verifier（可空，与授权请求一致）
     * @return 令牌
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    public OAuth2Token exchangeCode(String code, String codeVerifier) throws IOException, InterruptedException {
        StringBuilder form = new StringBuilder("grant_type=authorization_code")
                .append("&code=").append(enc(code))
                .append("&redirect_uri=").append(enc(config.redirectUri()));
        if (codeVerifier != null && !codeVerifier.isBlank()) {
            form.append("&code_verifier=").append(enc(codeVerifier));
        }
        return tokenRequest(form.toString());
    }

    /**
     * 刷新令牌。
     *
     * @param refreshToken refresh_token
     * @return 新令牌
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    public OAuth2Token refresh(String refreshToken) throws IOException, InterruptedException {
        return tokenRequest("grant_type=refresh_token&refresh_token=" + enc(refreshToken));
    }

    /**
     * 撤销令牌（登出时调用，失败不阻断本地登出）。
     *
     * @param token        待撤销令牌
     * @param tokenTypeHint {@code access_token} / {@code refresh_token}（可空）
     * @return 端点返回 2xx 时为 true
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    public boolean revoke(String token, String tokenTypeHint) throws IOException, InterruptedException {
        if (config.revocationEndpoint() == null || config.revocationEndpoint().isBlank()) {
            return false;
        }
        StringBuilder form = new StringBuilder("token=").append(enc(token));
        if (tokenTypeHint != null) {
            form.append("&token_type_hint=").append(enc(tokenTypeHint));
        }
        var builder = HttpClientFactory.of(config.revocationEndpoint())
                .method(HttpMethod.POST)
                .form()
                .body(withClientCredentials(form.toString()))
                .connectTimeout(TIMEOUT.toMillis())
                .readTimeout(TIMEOUT.toMillis());
        applyClientAuth(builder);
        return builder.execute().getStatusCode() / 100 == 2;
    }

    /**
     * 构建 RP-initiated 登出地址（OIDC）。
     *
     * @param idTokenHint                     id_token（可空）
     * @param postLogoutRedirectUri           登出后回跳（可空）
     * @param state                           防 CSRF（可空）
     * @return 登出地址；未配置 end_session_endpoint 返回 null
     */
    public String endSessionUrl(String idTokenHint, String postLogoutRedirectUri, String state) {
        String endpoint = config.endSessionEndpoint();
        if (endpoint == null || endpoint.isBlank()) {
            return null;
        }
        StringBuilder url = new StringBuilder(endpoint);
        url.append(endpoint.contains("?") ? '&' : '?').append("client_id=").append(enc(config.clientId()));
        if (idTokenHint != null) {
            url.append("&id_token_hint=").append(enc(idTokenHint));
        }
        if (postLogoutRedirectUri != null) {
            url.append("&post_logout_redirect_uri=").append(enc(postLogoutRedirectUri));
        }
        if (state != null) {
            url.append("&state=").append(enc(state));
        }
        return url.toString();
    }

    /**
     * 取用户信息（OIDC userinfo / OAuth2 自定义端点）。
     *
     * @param accessToken 访问令牌
     * @return 声明集合；未配置端点返回空 Map
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    public Map<String, Object> userInfo(String accessToken) throws IOException, InterruptedException {
        if (config.userinfoEndpoint() == null || config.userinfoEndpoint().isBlank()) {
            return Map.of();
        }
        ClientResponse response = HttpClientFactory.of(config.userinfoEndpoint())
                .method(HttpMethod.GET)
                .header("Authorization", "Bearer " + accessToken)
                .connectTimeout(TIMEOUT.toMillis())
                .readTimeout(TIMEOUT.toMillis())
                .execute();
        if (response.getStatusCode() / 100 != 2) {
            throw new AuthException("USERINFO_FAILED", "userinfo 返回 HTTP " + response.getStatusCode());
        }
        return Json.fromJson(response.getBodyString());
    }

    /**
     * 令牌端点通用请求。
     *
     * @param form 表单
     * @return 令牌
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    private OAuth2Token tokenRequest(String form) throws IOException, InterruptedException {
        var builder = HttpClientFactory.of(config.tokenEndpoint())
                .method(HttpMethod.POST)
                .form()
                .body(withClientCredentials(form))
                .connectTimeout(TIMEOUT.toMillis())
                .readTimeout(TIMEOUT.toMillis());
        applyClientAuth(builder);
        ClientResponse response = builder.execute();
        String body = response.getBodyString();
        if (response.getStatusCode() / 100 != 2) {
            throw new AuthException("TOKEN_FAILED", "令牌端点返回 HTTP " + response.getStatusCode() + " " + body);
        }
        OAuth2Token token = OAuth2Token.from(Json.fromJson(body), body);
        if (token == null) {
            throw new AuthException("TOKEN_INVALID", "令牌端点未返回 access_token: " + body);
        }
        return token;
    }

    /**
     * 非 Basic 方式时把 client_id/client_secret 拼进表单（公共客户端不带 secret）。
     *
     * @param form 原表单
     * @return 追加凭据后的表单
     */
    private String withClientCredentials(String form) {
        if (config.basicAuth()) {
            return form;
        }
        StringBuilder sb = new StringBuilder(form)
                .append("&client_id=").append(enc(config.clientId()));
        if (config.clientSecret() != null && !config.clientSecret().isBlank()) {
            sb.append("&client_secret=").append(enc(config.clientSecret()));
        }
        return sb.toString();
    }

    private void applyClientAuth(com.chua.common.support.network.client.HttpClientBuilder builder) {
        if (config.basicAuth() && config.clientSecret() != null && !config.clientSecret().isBlank()) {
            builder.basicAuth(config.clientId(), config.clientSecret());
        }
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }
}
