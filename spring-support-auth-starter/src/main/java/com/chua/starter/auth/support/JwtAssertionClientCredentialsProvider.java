package com.chua.starter.auth.support;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.network.client.ClientResponse;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.network.http.HttpMethod;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * OAuth2 <b>JWT client assertion</b> 认证（RFC 7523）。
 *
 * <p>先以私钥自签（{@code RS256}）或客户端密钥 HMAC（{@code HS256}）生成 {@code client_assertion}，
 * 再以 {@code grant_type=client_credentials} 换取 access_token；令牌带缓存与到期前刷新。</p>
 *
 * <p>适用：不发送 client_secret 的 IdP（OIDC / OAuth2 服务账号）、CAS 4.x 的 JWT 扩展等。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public class JwtAssertionClientCredentialsProvider implements RequestAuthProvider {

    /**
     * JWT bearer 的 client assertion 类型。
     */
    public static final String CLIENT_ASSERTION_TYPE = "urn:ietf:params:oauth:client-assertion-type:jwt-bearer";

    private static final long DEFAULT_EXPIRES_SECONDS = 300;
    private static final long REFRESH_AHEAD_SECONDS = 60;
    private static final long ASSERTION_TTL_SECONDS = 300;

    private final String tokenUrl;
    private final String clientId;
    private final String scope;
    private final String secret;
    private final PrivateKey privateKey;
    private final String algorithm;
    private final String audience;
    private final Duration timeout;

    private volatile String token;
    private volatile long expireAtMillis;

    private JwtAssertionClientCredentialsProvider(String tokenUrl, String clientId, String scope, String secret,
                                                  PrivateKey privateKey, String algorithm, String audience,
                                                  Duration timeout) {
        this.tokenUrl = Objects.requireNonNull(tokenUrl, "tokenUrl");
        this.clientId = Objects.requireNonNull(clientId, "clientId");
        this.scope = scope;
        this.secret = secret;
        this.privateKey = privateKey;
        this.algorithm = algorithm;
        this.audience = audience == null || audience.isBlank() ? tokenUrl : audience;
        this.timeout = timeout == null ? Duration.ofSeconds(20) : timeout;
    }

    /**
     * 私钥自签（RS256）。
     *
     * @param tokenUrl  令牌端点
     * @param clientId  client_id
     * @param privateKey 私钥
     * @param scope     scope（可空）
     * @return 提供者
     */
    public static JwtAssertionClientCredentialsProvider privateKey(String tokenUrl, String clientId,
                                                                   PrivateKey privateKey, String scope) {
        return new JwtAssertionClientCredentialsProvider(tokenUrl, clientId, scope, null,
                Objects.requireNonNull(privateKey, "privateKey"), "RS256", null, null);
    }

    /**
     * 客户端密钥 HMAC 自签（HS256）。
     *
     * @param tokenUrl  令牌端点
     * @param clientId  client_id
     * @param secret    客户端密钥
     * @param scope     scope（可空）
     * @return 提供者
     */
    public static JwtAssertionClientCredentialsProvider sharedSecret(String tokenUrl, String clientId,
                                                                    String secret, String scope) {
        return new JwtAssertionClientCredentialsProvider(tokenUrl, clientId, scope,
                Objects.requireNonNull(secret, "secret"), null, "HS256", null, null);
    }

    /**
     * 指定 audience（部分 IdP 要求 aud 是 issuer 而非 token 端点）。
     *
     * @param value aud
     * @return 本实例（返回新实例，不改原对象）
     */
    public JwtAssertionClientCredentialsProvider audience(String value) {
        return new JwtAssertionClientCredentialsProvider(tokenUrl, clientId, scope, secret, privateKey,
                algorithm, value, timeout);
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

    private synchronized String fetchToken() throws IOException, InterruptedException {
        if (token != null && System.currentTimeMillis() < expireAtMillis) {
            return token;
        }
        String assertion = buildAssertion();
        String form = "grant_type=client_credentials"
                + "&client_assertion_type=" + enc(CLIENT_ASSERTION_TYPE)
                + "&client_assertion=" + enc(assertion);
        if (scope != null && !scope.isBlank()) {
            form += "&scope=" + enc(scope);
        }
        ClientResponse response = HttpClientFactory.of(tokenUrl)
                .method(HttpMethod.POST)
                .form()
                .body(form)
                .connectTimeout(timeout.toMillis())
                .readTimeout(timeout.toMillis())
                .execute();
        String responseBody = response.getBodyString();
        if (response.getStatusCode() / 100 != 2) {
            throw new IOException("JWT assertion 换取令牌失败: HTTP " + response.getStatusCode() + " "
                    + safe(responseBody));
        }
        Map<String, Object> json = Json.fromJson(responseBody);
        Object accessToken = json == null ? null : json.get("access_token");
        if (accessToken == null || String.valueOf(accessToken).isBlank()) {
            throw new IOException("JWT assertion 令牌响应缺少 access_token: " + safe(responseBody));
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
        this.token = String.valueOf(accessToken);
        this.expireAtMillis = System.currentTimeMillis()
                + Math.max(1, expiresIn - REFRESH_AHEAD_SECONDS) * 1000L;
        return this.token;
    }

    /**
     * 构造 client_assertion（便于单测与排障）。
     *
     * @return 紧凑 JWT
     */
    public String buildAssertion() {
        long now = System.currentTimeMillis() / 1000L;
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", clientId);
        claims.put("sub", clientId);
        claims.put("aud", audience);
        claims.put("iat", now);
        claims.put("exp", now + ASSERTION_TTL_SECONDS);
        claims.put("jti", JwtSigner.newNonce());
        if (privateKey != null) {
            return JwtSigner.signRs(algorithm, privateKey, null, claims);
        }
        return JwtSigner.signHs(algorithm, secret, claims);
    }

    private static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String safe(String text) {
        String flat = text == null ? "" : text.replaceAll("\\s+", " ");
        return flat.length() > 200 ? flat.substring(0, 200) : flat;
    }
}
