package com.chua.starter.auth.support;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.network.client.ClientResponse;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.network.http.HttpMethod;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/**
 * OAuth2 <b>client_credentials</b> 认证：换取 access_token 后以 {@code Authorization: Bearer} 调用目标接口。
 *
 * <p>令牌带缓存，到期前 60 秒刷新；令牌端点未返回 {@code expires_in} 时按 300 秒保守缓存。
 * 线程安全：令牌字段 volatile，并发最坏多换一次，不影响正确性。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public class OAuth2ClientCredentialsProvider implements RequestAuthProvider {

    private static final long DEFAULT_EXPIRES_SECONDS = 300;
    private static final long REFRESH_AHEAD_SECONDS = 60;

    private final String tokenUrl;
    private final String clientId;
    private final String clientSecret;
    private final String scope;
    private final String extraParams;
    private final boolean basicAuth;
    private final Duration timeout;

    private volatile String token;
    private volatile long expireAtMillis;

    /**
     * 构造（client_secret_post）。
     *
     * @param tokenUrl     令牌端点
     * @param clientId     client_id
     * @param clientSecret client_secret
     */
    public OAuth2ClientCredentialsProvider(String tokenUrl, String clientId, String clientSecret) {
        this(tokenUrl, clientId, clientSecret, null, null, false);
    }

    /**
     * 构造。
     *
     * @param tokenUrl     令牌端点
     * @param clientId     client_id
     * @param clientSecret client_secret
     * @param scope        scope（可空，空格分隔）
     * @param extraParams  额外表单参数（可空，形如 {@code audience=xxx}）
     * @param basicAuth    true 使用 HTTP Basic 携带凭据，false 走表单
     */
    public OAuth2ClientCredentialsProvider(String tokenUrl, String clientId, String clientSecret,
                                           String scope, String extraParams, boolean basicAuth) {
        this.tokenUrl = Objects.requireNonNull(tokenUrl, "tokenUrl");
        this.clientId = Objects.requireNonNull(clientId, "clientId");
        this.clientSecret = Objects.requireNonNull(clientSecret, "clientSecret");
        this.scope = scope;
        this.extraParams = extraParams;
        this.basicAuth = basicAuth;
        this.timeout = Duration.ofSeconds(20);
    }

    @Override
    public Map<String, String> headers(String method, String uriToSign, String body)
            throws IOException, InterruptedException {
        String current = token;
        if (current == null || System.currentTimeMillis() >= expireAtMillis) {
            current = fetchToken();
        }
        return Map.of("Authorization", "Bearer " + current);
    }

    /**
     * 换取令牌（带双重检查）。
     *
     * @return access_token
     * @throws IOException          换取失败
     * @throws InterruptedException 线程中断
     */
    private synchronized String fetchToken() throws IOException, InterruptedException {
        if (token != null && System.currentTimeMillis() < expireAtMillis) {
            return token;
        }
        StringBuilder form = new StringBuilder().append("grant_type=client_credentials");
        if (!basicAuth) {
            form.append("&client_id=").append(enc(clientId))
                    .append("&client_secret=").append(enc(clientSecret));
        }
        if (scope != null && !scope.isBlank()) {
            form.append("&scope=").append(enc(scope));
        }
        if (extraParams != null && !extraParams.isBlank()) {
            form.append('&').append(extraParams);
        }
        var builder = HttpClientFactory.of(tokenUrl)
                .method(HttpMethod.POST)
                .form()
                .body(form.toString())
                .connectTimeout(timeout.toMillis())
                .readTimeout(timeout.toMillis());
        if (basicAuth) {
            builder.basicAuth(clientId, clientSecret);
        }
        ClientResponse response = builder.execute();
        if (response.getStatusCode() < 200 || response.getStatusCode() >= 300) {
            throw new IOException("OAuth2 client_credentials 换取令牌失败: HTTP "
                    + response.getStatusCode() + " " + safe(response.getBodyString()));
        }
        Map<String, Object> json = Json.fromJson(response.getBodyString());
        Object accessToken = json == null ? null : json.get("access_token");
        if (accessToken == null || String.valueOf(accessToken).isBlank()) {
            throw new IOException("OAuth2 令牌响应缺少 access_token: " + safe(response.getBodyString()));
        }
        long expiresIn = DEFAULT_EXPIRES_SECONDS;
        Object expires = json.get("expires_in");
        if (expires != null) {
            try {
                expiresIn = Long.parseLong(String.valueOf(expires));
            } catch (NumberFormatException ignored) {
                expiresIn = DEFAULT_EXPIRES_SECONDS;
            }
        }
        long ttl = Math.max(1, expiresIn - REFRESH_AHEAD_SECONDS);
        this.token = String.valueOf(accessToken);
        this.expireAtMillis = System.currentTimeMillis() + ttl * 1000L;
        return this.token;
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String safe(String text) {
        String flat = text == null ? "" : text.replaceAll("\\s+", " ");
        return flat.length() > 200 ? flat.substring(0, 200) : flat;
    }
}
