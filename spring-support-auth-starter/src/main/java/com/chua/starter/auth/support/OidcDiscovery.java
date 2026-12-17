package com.chua.starter.auth.support;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.network.client.ClientResponse;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.network.http.HttpMethod;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;

/**
 * OIDC discovery：读取 {@code <issuer>/.well-known/openid-configuration}，把端点填进 {@link OAuth2Config}。
 *
 * @author CH
 * @since 4.0.0.61
 */
public final class OidcDiscovery {

    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    private OidcDiscovery() {
    }

    /**
     * 拉取 OIDC 元数据。
     *
     * @param issuer 颁发者（如 {@code https://idp.example.com}，末尾斜杠可有可无）
     * @return 元数据
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    public static Map<String, Object> discover(String issuer) throws IOException, InterruptedException {
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("issuer 不能为空");
        }
        String base = issuer.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String url = base + "/.well-known/openid-configuration";
        ClientResponse response = HttpClientFactory.of(url)
                .method(HttpMethod.GET)
                .connectTimeout(TIMEOUT.toMillis())
                .readTimeout(TIMEOUT.toMillis())
                .execute();
        if (response.getStatusCode() / 100 != 2) {
            throw new AuthException("DISCOVERY_FAILED", "OIDC discovery 返回 HTTP " + response.getStatusCode());
        }
        Map<String, Object> metadata = Json.fromJson(response.getBodyString());
        if (metadata == null || metadata.get("authorization_endpoint") == null) {
            throw new AuthException("DISCOVERY_INVALID", "OIDC 元数据缺少 authorization_endpoint");
        }
        return metadata;
    }

    /**
     * 用 discovery 结果组装 OAuth2 配置。
     *
     * @param metadata       discovery 结果
     * @param clientId       client_id
     * @param clientSecret   client_secret（公共客户端可空）
     * @param redirectUri    回调地址
     * @param scope          scope（默认 {@code openid profile email}）
     * @param basicAuth      是否用 HTTP Basic 传凭据
     * @return 配置
     */
    public static OAuth2Config toConfig(Map<String, Object> metadata, String clientId, String clientSecret,
                                        String redirectUri, String scope, boolean basicAuth) {
        return new OAuth2Config(
                str(metadata.get("authorization_endpoint")),
                str(metadata.get("token_endpoint")),
                str(metadata.get("userinfo_endpoint")),
                str(metadata.get("revocation_endpoint")),
                str(metadata.get("end_session_endpoint")),
                clientId, clientSecret, redirectUri,
                scope == null || scope.isBlank() ? "openid profile email" : scope,
                basicAuth);
    }

    /**
     * 取 JWKS 地址（用于 {@link JwtVerifier#builder()} 装公钥）。
     *
     * @param metadata discovery 结果
     * @return jwks_uri，缺失返回 null
     */
    public static String jwksUri(Map<String, Object> metadata) {
        return metadata == null ? null : str(metadata.get("jwks_uri"));
    }

    /**
     * 取 issuer（校验 id_token 的 iss）。
     *
     * @param metadata discovery 结果
     * @return issuer，缺失返回 null
     */
    public static String issuer(Map<String, Object> metadata) {
        return metadata == null ? null : str(metadata.get("issuer"));
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
