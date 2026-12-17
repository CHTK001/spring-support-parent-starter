package com.chua.starter.auth.support;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.network.http.HttpMethod;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * JWT 校验器：支持 HS256/384/512 与 RS256/384/512，校验签名、{@code exp}/{@code nbf}（含时钟偏移）、
 * {@code iss} 与 {@code aud}。可用于 OIDC id_token 与任意 Bearer JWT。
 *
 * <p>公钥来源：直接给 {@link PublicKey}，或给 JWKS JSON（{@code {"keys":[...]}}）/ JWKS 地址（OIDC 的
 * {@code jwks_uri}），按 {@code kid} 选择；未找到 kid 时若只有一个公钥则回退使用它。</p>
 *
 * <p>不支持（显式拒绝，不静默放行）：{@code alg=none}、ES*（ECDSA 需 JOSE 的 r||s 格式转换）。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public final class JwtVerifier {

    private final Map<String, byte[]> hmacKeys;
    private final Map<String, PublicKey> rsaKeys;
    private final String issuer;
    private final Set<String> audiences;
    private final long skewSeconds;

    private JwtVerifier(Map<String, byte[]> hmacKeys, Map<String, PublicKey> rsaKeys, String issuer,
                        Set<String> audiences, long skewSeconds) {
        this.hmacKeys = hmacKeys;
        this.rsaKeys = rsaKeys;
        this.issuer = issuer;
        this.audiences = audiences;
        this.skewSeconds = skewSeconds;
    }

    /**
     * 建构建器。
     *
     * @return 构建器
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * 校验令牌。
     *
     * @param token JWT
     * @return 通过校验的身份
     * @throws AuthException 签名/声明不合法
     */
    public VerifiedPrincipal verify(String token) {
        if (token == null || token.isBlank()) {
            throw new AuthException("TOKEN_MISSING", "令牌为空");
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            throw new AuthException("TOKEN_MALFORMED", "JWT 结构不合法");
        }
        Map<String, Object> header = Json.fromJson(base64UrlDecodeToString(parts[0]));
        Map<String, Object> claims = Json.fromJson(base64UrlDecodeToString(parts[1]));
        if (header == null || claims == null) {
            throw new AuthException("TOKEN_MALFORMED", "JWT 头部或载荷无法解析");
        }
        String alg = String.valueOf(header.get("alg"));
        String kid = header.get("kid") == null ? null : String.valueOf(header.get("kid"));
        byte[] signature = base64UrlDecode(parts[2]);
        byte[] signingInput = (parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII);
        verifySignature(alg, kid, signingInput, signature);

        long now = System.currentTimeMillis() / 1000L;
        long exp = number(claims.get("exp"), 0);
        long nbf = number(claims.get("nbf"), 0);
        if (exp > 0 && now - skewSeconds > exp) {
            throw new AuthException("TOKEN_EXPIRED", "令牌已过期");
        }
        if (nbf > 0 && now + skewSeconds < nbf) {
            throw new AuthException("TOKEN_NOT_YET_VALID", "令牌尚未生效");
        }
        String iss = claims.get("iss") == null ? null : String.valueOf(claims.get("iss"));
        if (issuer != null && !issuer.equals(iss)) {
            throw new AuthException("TOKEN_ISSUER_MISMATCH", "签发者不匹配: " + iss);
        }
        List<String> aud = audienceOf(claims.get("aud"));
        if (!audiences.isEmpty() && aud.stream().noneMatch(audiences::contains)) {
            throw new AuthException("TOKEN_AUDIENCE_MISMATCH", "受众不匹配: " + aud);
        }
        return new VerifiedPrincipal(claims.get("sub") == null ? null : String.valueOf(claims.get("sub")),
                iss, aud, exp, nbf, claims);
    }

    private void verifySignature(String alg, String kid, byte[] signingInput, byte[] signature) {
        String upper = alg == null ? "" : alg.toUpperCase(java.util.Locale.ROOT);
        if ("NONE".equals(upper)) {
            throw new AuthException("TOKEN_ALG_FORBIDDEN", "拒绝 alg=none 的令牌");
        }
        if (upper.startsWith("HS")) {
            byte[] key = selectHmac(kid);
            if (key == null) {
                throw new AuthException("TOKEN_KEY_MISSING", "未配置 HMAC 密钥");
            }
            String macAlg = switch (upper) {
                case "HS384" -> "HmacSHA384";
                case "HS512" -> "HmacSHA512";
                default -> "HmacSHA256";
            };
            try {
                Mac mac = Mac.getInstance(macAlg);
                mac.init(new SecretKeySpec(key, macAlg));
                byte[] expected = mac.doFinal(signingInput);
                if (!java.security.MessageDigest.isEqual(expected, signature)) {
                    throw new AuthException("TOKEN_SIGNATURE_INVALID", "签名校验失败");
                }
            } catch (AuthException e) {
                throw e;
            } catch (Exception e) {
                throw new AuthException("TOKEN_SIGNATURE_ERROR", "签名校验异常: " + e.getMessage(), e);
            }
            return;
        }
        if (upper.startsWith("RS")) {
            PublicKey key = selectRsa(kid);
            if (key == null) {
                throw new AuthException("TOKEN_KEY_MISSING", "未找到匹配的 RSA 公钥 (kid=" + kid + ")");
            }
            String sigAlg = switch (upper) {
                case "RS384" -> "SHA384withRSA";
                case "RS512" -> "SHA512withRSA";
                default -> "SHA256withRSA";
            };
            try {
                Signature verifier = Signature.getInstance(sigAlg);
                verifier.initVerify(key);
                verifier.update(signingInput);
                if (!verifier.verify(signature)) {
                    throw new AuthException("TOKEN_SIGNATURE_INVALID", "签名校验失败");
                }
            } catch (AuthException e) {
                throw e;
            } catch (Exception e) {
                throw new AuthException("TOKEN_SIGNATURE_ERROR", "签名校验异常: " + e.getMessage(), e);
            }
            return;
        }
        throw new AuthException("TOKEN_ALG_UNSUPPORTED", "暂不支持算法: " + alg);
    }

    private byte[] selectHmac(String kid) {
        if (kid != null && hmacKeys.containsKey(kid)) {
            return hmacKeys.get(kid);
        }
        if (hmacKeys.size() == 1) {
            return hmacKeys.values().iterator().next();
        }
        return hmacKeys.get("");
    }

    private PublicKey selectRsa(String kid) {
        if (kid != null && rsaKeys.containsKey(kid)) {
            return rsaKeys.get(kid);
        }
        if (rsaKeys.size() == 1) {
            return rsaKeys.values().iterator().next();
        }
        return rsaKeys.get("");
    }

    private static long number(Object value, long defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private static List<String> audienceOf(Object aud) {
        List<String> result = new ArrayList<>();
        if (aud instanceof Collection<?> collection) {
            collection.forEach(item -> result.add(String.valueOf(item)));
        } else if (aud != null) {
            result.add(String.valueOf(aud));
        }
        return result;
    }

    private static String base64UrlDecodeToString(String value) {
        return new String(base64UrlDecode(value), StandardCharsets.UTF_8);
    }

    private static byte[] base64UrlDecode(String value) {
        String normalized = value.replace('-', '+').replace('_', '/');
        int remainder = normalized.length() % 4;
        if (remainder > 0) {
            normalized = normalized + "====".substring(remainder);
        }
        return Base64.getDecoder().decode(normalized);
    }

    /**
     * 从 JWKS JSON 解析 RSA 公钥（按 kid 建索引）。
     *
     * @param jwksJson JWKS
     * @return kid → 公钥（无 kid 用空串）
     */
    public static Map<String, PublicKey> parseJwks(String jwksJson) {
        Map<String, PublicKey> keys = new HashMap<>();
        if (jwksJson == null || jwksJson.isBlank()) {
            return keys;
        }
        Map<String, Object> json = Json.fromJson(jwksJson);
        Object rawKeys = json == null ? null : json.get("keys");
        if (!(rawKeys instanceof Collection<?> list)) {
            return keys;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> key)) {
                continue;
            }
            if (!"RSA".equalsIgnoreCase(String.valueOf(key.get("kty")))) {
                continue;
            }
            Object n = key.get("n");
            Object e = key.get("e");
            if (n == null || e == null) {
                continue;
            }
            try {
                BigInteger modulus = new BigInteger(1, base64UrlDecode(String.valueOf(n)));
                BigInteger exponent = new BigInteger(1, base64UrlDecode(String.valueOf(e)));
                PublicKey publicKey = KeyFactory.getInstance("RSA")
                        .generatePublic(new RSAPublicKeySpec(modulus, exponent));
                String kid = key.get("kid") == null ? "" : String.valueOf(key.get("kid"));
                keys.put(kid, publicKey);
            } catch (Exception ignored) {
                // 单条坏键不影响其它键
            }
        }
        return keys;
    }

    /**
     * 从 JWKS 地址拉取并解析（OIDC 的 jwks_uri）。
     *
     * @param jwksUri 地址
     * @return kid → 公钥
     * @throws Exception 拉取失败
     */
    public static Map<String, PublicKey> fetchJwks(String jwksUri) throws Exception {
        if (jwksUri == null || jwksUri.isBlank()) {
            return Map.of();
        }
        var response = HttpClientFactory.of(jwksUri)
                .method(HttpMethod.GET)
                .connectTimeout(Duration.ofSeconds(20).toMillis())
                .readTimeout(Duration.ofSeconds(20).toMillis())
                .execute();
        if (response.getStatusCode() / 100 != 2) {
            throw new AuthException("JWKS_FAILED", "JWKS 返回 HTTP " + response.getStatusCode());
        }
        return parseJwks(response.getBodyString());
    }

    /**
     * 校验器构建器。
     */
    public static final class Builder {
        private final Map<String, byte[]> hmacKeys = new HashMap<>();
        private final Map<String, PublicKey> rsaKeys = new HashMap<>();
        private String issuer;
        private final Set<String> audiences = new LinkedHashSet<>();
        private long skewSeconds = 60;

        /**
         * HMAC 密钥（kid 为空表示默认）。
         *
         * @param kid   kid（可空）
         * @param secret 密钥
         * @return 本构建器
         */
        public Builder hmacSecret(String kid, String secret) {
            hmacKeys.put(kid == null ? "" : kid, Objects.requireNonNull(secret).getBytes(StandardCharsets.UTF_8));
            return this;
        }

        /**
         * RSA 公钥（kid 为空表示默认）。
         *
         * @param kid kid（可空）
         * @param key 公钥
         * @return 本构建器
         */
        public Builder rsaPublicKey(String kid, PublicKey key) {
            rsaKeys.put(kid == null ? "" : kid, Objects.requireNonNull(key));
            return this;
        }

        /**
         * 直接给 JWKS JSON。
         *
         * @param jwksJson JWKS
         * @return 本构建器
         */
        public Builder jwks(String jwksJson) {
            rsaKeys.putAll(parseJwks(jwksJson));
            return this;
        }

        /**
         * 从 jwks_uri 拉公钥。
         *
         * @param jwksUri 地址
         * @return 本构建器
         * @throws Exception 拉取失败
         */
        public Builder jwksUri(String jwksUri) throws Exception {
            rsaKeys.putAll(fetchJwks(jwksUri));
            return this;
        }

        /**
         * 期望的 issuer。
         *
         * @param value iss
         * @return 本构建器
         */
        public Builder issuer(String value) {
            this.issuer = value;
            return this;
        }

        /**
         * 期望的受众（任一命中即通过）。
         *
         * @param values aud
         * @return 本构建器
         */
        public Builder audience(String... values) {
            if (values != null) {
                for (String value : values) {
                    if (value != null && !value.isBlank()) {
                        audiences.add(value);
                    }
                }
            }
            return this;
        }

        /**
         * 时钟偏移（秒，默认 60）。
         *
         * @param seconds 偏移
         * @return 本构建器
         */
        public Builder skewSeconds(long seconds) {
            this.skewSeconds = Math.max(0, seconds);
            return this;
        }

        /**
         * 构建。
         *
         * @return 校验器
         */
        public JwtVerifier build() {
            if (hmacKeys.isEmpty() && rsaKeys.isEmpty()) {
                throw new IllegalStateException("至少需要配置一个 HMAC 密钥或 RSA 公钥");
            }
            return new JwtVerifier(hmacKeys, rsaKeys, issuer, audiences, skewSeconds);
        }
    }
}
