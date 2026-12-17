package com.chua.starter.auth.support;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OAuth2 / OIDC 协议门户测试：入口 = {@link OAuth2Client}、{@link OidcDiscovery}、{@link OAuth2Config}。
 *
 * <p>钉住授权跳转参数、PKCE S256（RFC 7636 官方向量）、登出地址与 discovery 结果映射。</p>
 */
class OAuth2ClientTest {

    private static OAuth2Config config() {
        return new OAuth2Config("https://idp.example.com/authorize",
                "https://idp.example.com/token",
                "https://idp.example.com/userinfo",
                "https://idp.example.com/revoke",
                "https://idp.example.com/logout",
                "client-1", "secret-1", "https://app.example.com/callback",
                "openid profile", false);
    }

    /**
     * 授权地址必须带 response_type / client_id / redirect_uri / scope / state / PKCE。
     */
    @Test
    void authorizationUrlCarriesRequiredParameters() {
        String url = new OAuth2Client(config()).authorizationUrl("state-1", "challenge-1");
        assertTrue(url.startsWith("https://idp.example.com/authorize?"));
        assertTrue(url.contains("response_type=code"));
        assertTrue(url.contains("client_id=client-1"));
        assertTrue(url.contains("redirect_uri=https%3A%2F%2Fapp.example.com%2Fcallback"));
        assertTrue(url.contains("scope=openid+profile"));
        assertTrue(url.contains("state=state-1"));
        assertTrue(url.contains("code_challenge=challenge-1"));
        assertTrue(url.contains("code_challenge_method=S256"));
    }

    /**
     * PKCE S256 必须与 RFC 7636 附录 B 向量一致。
     */
    @Test
    void pkceMatchesRfc7636Vector() {
        String verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", OAuth2Client.codeChallengeS256(verifier));
        assertTrue(OAuth2Client.newCodeVerifier().length() >= 43);
    }

    /**
     * 登出地址：缺 end_session_endpoint 返回 null；有端点时带 id_token_hint 与回跳。
     */
    @Test
    void endSessionUrlBehaviour() {
        OAuth2Client client = new OAuth2Client(config());
        String url = client.endSessionUrl("id-token", "https://app.example.com/bye", "s");
        assertTrue(url.startsWith("https://idp.example.com/logout?"));
        assertTrue(url.contains("id_token_hint=id-token"));
        assertTrue(url.contains("post_logout_redirect_uri=https%3A%2F%2Fapp.example.com%2Fbye"));
        assertTrue(url.contains("state=s"));

        OAuth2Config noLogout = new OAuth2Config("https://idp/authorize", "https://idp/token",
                null, null, null, "c", null, "https://app/cb", "", false);
        assertNull(new OAuth2Client(noLogout).endSessionUrl(null, null, null));
    }

    /**
     * discovery 映射：端点与默认 scope 都要落到配置；缺 authorization_endpoint 直接拒绝。
     */
    @Test
    void oidcDiscoveryMapping() {
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("authorization_endpoint", "https://idp/authorize");
        metadata.put("token_endpoint", "https://idp/token");
        metadata.put("userinfo_endpoint", "https://idp/userinfo");
        metadata.put("end_session_endpoint", "https://idp/logout");
        metadata.put("jwks_uri", "https://idp/jwks");
        metadata.put("issuer", "https://idp");

        OAuth2Config mapped = OidcDiscovery.toConfig(metadata, "c1", "s1", "https://app/cb", null, true);
        assertEquals("https://idp/authorize", mapped.authorizationEndpoint());
        assertEquals("https://idp/token", mapped.tokenEndpoint());
        assertEquals("openid profile email", mapped.scope());
        assertTrue(mapped.basicAuth());
        assertEquals("https://idp/jwks", OidcDiscovery.jwksUri(metadata));
        assertEquals("https://idp", OidcDiscovery.issuer(metadata));

        assertEquals("authorizationEndpoint 不能为空", assertThrows(IllegalArgumentException.class,
                () -> OidcDiscovery.toConfig(Map.of(), "c", null, "https://app/cb", null, false)).getMessage());
    }

    /**
     * OAuth2 令牌响应映射：缺 access_token 视为无效；expires_in 非法按 0。
     */
    @Test
    void tokenMapping() {
        OAuth2Token token = OAuth2Token.from(Map.of("access_token", "at", "expires_in", "not-a-number",
                "token_type", "bearer"), "raw");
        assertEquals("at", token.accessToken());
        assertEquals("bearer", token.tokenType());
        assertEquals(0, token.expiresIn());
        assertNull(OAuth2Token.from(Map.of("token_type", "Bearer"), "{}"));

        OAuth2Token defaultType = OAuth2Token.from(Map.of("access_token", "at"), "raw");
        assertEquals("Bearer", defaultType.tokenType());
    }

    /**
     * 取用户信息时未配置端点返回空 Map（不发起请求）。
     */
    @Test
    void userInfoWithoutEndpointReturnsEmpty() throws Exception {
        OAuth2Config noUserInfo = new OAuth2Config("https://idp/authorize", "https://idp/token",
                null, null, null, "c", null, "https://app/cb", "", false);
        assertEquals(Map.of(), new OAuth2Client(noUserInfo).userInfo("token"));
    }
}
