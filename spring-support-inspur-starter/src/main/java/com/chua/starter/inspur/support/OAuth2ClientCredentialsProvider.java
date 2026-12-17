package com.chua.starter.inspur.support;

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
 * OAuth2 <b>client_credentials</b> 认证：先取 access_token（带缓存与到期前刷新），再以
 * {@code Authorization: Bearer <token>} 调用目标接口。
 *
 * <p>适用于 OIDC / OAuth2 的机器对机器场景（如浪潮云某些平台或企业 IdP）。
 * 令牌端点返回标准 OAuth2 响应即可（{@code access_token} / {@code expires_in}）；
 * 未返回 {@code expires_in} 时按 5 分钟保守缓存。</p>
 *
 * <p>线程安全：令牌字段为 volatile，并发时可能重复换取一次，但不影响正确性。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public class OAuth2ClientCredentialsProvider implements InspurAuthProvider {

    /**
     * 默认保守缓存（秒）。
     */
    private static final long DEFAULT_EXPIRES_SECONDS = 300;
    /**
     * 到期前提前刷新的秒数。
     */
    private static final long REFRESH_AHEAD_SECONDS = 60;

    private final String tokenUrl;
    private final String clientId;
    private final String clientSecret;
    private final String scope;
    private final String extraParams;
    private final Duration timeout;

    private volatile String token;
    private volatile long expireAtMillis;

    /**
     * 构造（无 scope、无额外参数）。
     *
     * @param tokenUrl     令牌端点
     * @param clientId     client_id
     * @param clientSecret client_secret
     */
    public OAuth2ClientCredentialsProvider(String tokenUrl, String clientId, String clientSecret) {
        this(tokenUrl, clientId, clientSecret, null, null);
    }

    /**
     * 构造。
     *
     * @param tokenUrl     令牌端点
     * @param clientId     client_id
     * @param clientSecret client_secret
     * @param scope        scope（可空，多个用空格分隔）
     * @param extraParams  额外表单参数（可空，形如 {@code a=1&b=2}，如 resource/audience）
     */
    public OAuth2ClientCredentialsProvider(String tokenUrl, String clientId, String clientSecret,
                                           String scope, String extraParams) {
        this.tokenUrl = Objects.requireNonNull(tokenUrl, "tokenUrl");
        this.clientId = Objects.requireNonNull(clientId, "clientId");
        this.clientSecret = Objects.requireNonNull(clientSecret, "clientSecret");
        this.scope = scope;
        this.extraParams = extraParams;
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
     * 换取令牌并更新缓存。
     *
     * @return access_token
     * @throws IOException          换取失败
     * @throws InterruptedException 线程中断
     */
    private synchronized String fetchToken() throws IOException, InterruptedException {
        if (token != null && System.currentTimeMillis() < expireAtMillis) {
            return token;
        }
        StringBuilder form = new StringBuilder()
                .append("grant_type=client_credentials")
                .append("&client_id=").append(enc(clientId))
                .append("&client_secret=").append(enc(clientSecret));
        if (scope != null && !scope.isBlank()) {
            form.append("&scope=").append(enc(scope));
        }
        if (extraParams != null && !extraParams.isBlank()) {
            form.append('&').append(extraParams);
        }
        ClientResponse response = HttpClientFactory.of(tokenUrl)
                .method(HttpMethod.POST)
                .form()
                .body(form.toString())
                .connectTimeout(timeout.toMillis())
                .readTimeout(timeout.toMillis())
                .execute();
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
        return text == null ? "" : text.replaceAll("\\s+", " ").substring(0, Math.min(200, text.replaceAll("\\s+", " ").length()));
    }
}
