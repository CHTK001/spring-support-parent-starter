package com.chua.starter.auth.support;

import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JWT 门户测试：入口 = {@link JwtVerifier} 与 {@link JwtSigner}。
 *
 * <p>用真实 HMAC 与 RSA 密钥对签发后再校验，覆盖过期、受众、issuer 与 alg=none 拒绝。</p>
 */
class JwtVerifierTest {

    /**
     * HS256 往返：声明原样读出。
     */
    @Test
    void hs256RoundTrip() throws Exception {
        long exp = System.currentTimeMillis() / 1000L + 300;
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", "user-1");
        claims.put("iss", "https://idp.example.com");
        claims.put("aud", List.of("client-a", "client-b"));
        claims.put("exp", exp);
        String token = JwtSigner.signHs("HS256", "s3cret", claims);

        JwtVerifier verifier = JwtVerifier.builder()
                .hmacSecret(null, "s3cret")
                .issuer("https://idp.example.com")
                .audience("client-b")
                .build();
        VerifiedPrincipal principal = verifier.verify(token);
        assertEquals("user-1", principal.subject());
        assertEquals(List.of("client-a", "client-b"), principal.audience());
        assertEquals(exp, principal.expiresAt());
    }

    /**
     * 错误密钥必须签名失败。
     */
    @Test
    void wrongHmacSecretFails() {
        String token = JwtSigner.signHs("HS256", "right", Map.of("sub", "u"));
        JwtVerifier verifier = JwtVerifier.builder().hmacSecret(null, "wrong").build();
        AuthException error = assertThrows(AuthException.class, () -> verifier.verify(token));
        assertEquals("TOKEN_SIGNATURE_INVALID", error.getCode());
    }

    /**
     * 过期令牌必须拒绝。
     */
    @Test
    void expiredTokenRejected() {
        String token = JwtSigner.signHs("HS256", "k", Map.of("sub", "u",
                "exp", System.currentTimeMillis() / 1000L - 600));
        JwtVerifier verifier = JwtVerifier.builder().hmacSecret(null, "k").skewSeconds(0).build();
        assertEquals("TOKEN_EXPIRED", assertThrows(AuthException.class, () -> verifier.verify(token)).getCode());
    }

    /**
     * 受众与签发者不匹配必须拒绝。
     */
    @Test
    void audienceAndIssuerMismatchRejected() {
        String token = JwtSigner.signHs("HS256", "k", Map.of("sub", "u", "iss", "issuer-a", "aud", "app-a"));
        JwtVerifier audienceVerifier = JwtVerifier.builder().hmacSecret(null, "k").audience("app-b").build();
        assertEquals("TOKEN_AUDIENCE_MISMATCH",
                assertThrows(AuthException.class, () -> audienceVerifier.verify(token)).getCode());

        JwtVerifier issuerVerifier = JwtVerifier.builder().hmacSecret(null, "k").issuer("issuer-b").build();
        assertEquals("TOKEN_ISSUER_MISMATCH",
                assertThrows(AuthException.class, () -> issuerVerifier.verify(token)).getCode());
    }

    /**
     * RS256 往返（真实 RSA 密钥对）。
     */
    @Test
    void rs256RoundTrip() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();

        String token = JwtSigner.signRs("RS256", keyPair.getPrivate(), "kid-1",
                Map.of("sub", "service-a", "kid", "kid-1"));
        JwtVerifier verifier = JwtVerifier.builder()
                .rsaPublicKey("kid-1", keyPair.getPublic())
                .skewSeconds(0)
                .build();
        assertEquals("service-a", verifier.verify(token).subject());
    }

    /**
     * alg=none 与结构错误必须拒绝。
     */
    @Test
    void algNoneRejected() {
        String header = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String payload = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"u\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String token = header + "." + payload + ".";
        JwtVerifier verifier = JwtVerifier.builder().hmacSecret(null, "k").build();
        assertEquals("TOKEN_ALG_FORBIDDEN", assertThrows(AuthException.class, () -> verifier.verify(token)).getCode());
        assertEquals("TOKEN_MALFORMED", assertThrows(AuthException.class, () -> verifier.verify("abc")).getCode());
    }

    /**
     * JWKS 解析：真实 RSA 公钥的 n/e 编码成 JWK 后能被还原。
     */
    @Test
    void parsesJwksFromRsaKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        java.security.interfaces.RSAPublicKey rsa = (java.security.interfaces.RSAPublicKey) keyPair.getPublic();
        String n = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(unsigned(rsa.getModulus()));
        String e = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(unsigned(rsa.getPublicExponent()));
        String jwks = "{\"keys\":[{\"kty\":\"RSA\",\"kid\":\"k1\",\"use\":\"sig\",\"n\":\"" + n
                + "\",\"e\":\"" + e + "\"}]}";
        Map<String, java.security.PublicKey> keys = JwtVerifier.parseJwks(jwks);
        assertTrue(keys.containsKey("k1"));

        String token = JwtSigner.signRs("RS256", keyPair.getPrivate(), "k1", Map.of("sub", "s"));
        assertEquals("s", JwtVerifier.builder().jwks(jwks).build().verify(token).subject());
    }

    private static byte[] unsigned(java.math.BigInteger value) {
        byte[] bytes = value.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) {
            byte[] trimmed = new byte[bytes.length - 1];
            System.arraycopy(bytes, 1, trimmed, 0, trimmed.length);
            return trimmed;
        }
        return bytes;
    }
}
