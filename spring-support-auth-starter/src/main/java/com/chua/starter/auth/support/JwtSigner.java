package com.chua.starter.auth.support;

import com.chua.common.support.lang.json.Json;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * JWT 签发器：生成 HS256/384/512 与 RS256/384/512 的紧凑令牌。
 *
 * <p>用于出站认证（{@code client_assertion} / 服务间令牌）与联调造数；入站校验用 {@link JwtVerifier}。
 * 生成的头部固定 {@code typ=JWT}，算法与 {@link JwtVerifier} 支持的集合一致。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public final class JwtSigner {

    private static final SecureRandom RANDOM = new SecureRandom();

    private JwtSigner() {
    }

    /**
     * HMAC 签发。
     *
     * @param algorithm HS256 / HS384 / HS512
     * @param secret    密钥（UTF-8）
     * @param claims    声明（不得含 null 值，可传 {@code exp} 秒级时间戳）
     * @return 紧凑 JWT
     */
    public static String signHs(String algorithm, String secret, Map<String, ?> claims) {
        Objects.requireNonNull(secret, "secret");
        String alg = normalizeHs(algorithm);
        String signingInput = signingInput(header(alg, null), claims);
        try {
            Mac mac = Mac.getInstance(javaHmacAlgorithm(alg));
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), mac.getAlgorithm()));
            byte[] signature = mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signingInput + "." + base64Url(signature);
        } catch (Exception e) {
            throw new IllegalStateException("JWT 签发失败: " + e.getMessage(), e);
        }
    }

    /**
     * RSA 签发（私钥由调用方保管，公钥交对方或发布到 JWKS）。
     *
     * @param algorithm RS256 / RS384 / RS512
     * @param privateKey 私钥
     * @param kid        密钥标识（可空）
     * @param claims     声明
     * @return 紧凑 JWT
     */
    public static String signRs(String algorithm, PrivateKey privateKey, String kid, Map<String, ?> claims) {
        Objects.requireNonNull(privateKey, "privateKey");
        String alg = normalizeRs(algorithm);
        String signingInput = signingInput(header(alg, kid), claims);
        try {
            Signature signer = Signature.getInstance(javaRsaAlgorithm(alg));
            signer.initSign(privateKey);
            signer.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return signingInput + "." + base64Url(signer.sign());
        } catch (Exception e) {
            throw new IllegalStateException("JWT 签发失败: " + e.getMessage(), e);
        }
    }

    /**
     * 生成随机 nonce（32 字节 Base64URL）。
     *
     * @return nonce
     */
    public static String newNonce() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return base64Url(bytes);
    }

    private static String header(String alg, String kid) {
        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", alg);
        header.put("typ", "JWT");
        if (kid != null && !kid.isBlank()) {
            header.put("kid", kid);
        }
        return base64Url(Json.toJson(header).getBytes(StandardCharsets.UTF_8));
    }

    private static String signingInput(String encodedHeader, Map<String, ?> claims) {
        if (claims == null || claims.isEmpty()) {
            throw new IllegalArgumentException("JWT claims 不能为空");
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        claims.forEach((k, v) -> {
            if (k != null && v != null) {
                payload.put(k, v);
            }
        });
        String encodedPayload = base64Url(Json.toJson(payload).getBytes(StandardCharsets.UTF_8));
        return encodedHeader + "." + encodedPayload;
    }

    private static String normalizeHs(String algorithm) {
        String upper = algorithm == null ? "" : algorithm.trim().toUpperCase(java.util.Locale.ROOT).replace("-", "");
        return switch (upper) {
            case "HS384" -> "HS384";
            case "HS512" -> "HS512";
            default -> "HS256";
        };
    }

    private static String normalizeRs(String algorithm) {
        String upper = algorithm == null ? "" : algorithm.trim().toUpperCase(java.util.Locale.ROOT).replace("-", "");
        return switch (upper) {
            case "RS384" -> "RS384";
            case "RS512" -> "RS512";
            default -> "RS256";
        };
    }

    private static String javaHmacAlgorithm(String alg) {
        return switch (alg) {
            case "HS384" -> "HmacSHA384";
            case "HS512" -> "HmacSHA512";
            default -> "HmacSHA256";
        };
    }

    private static String javaRsaAlgorithm(String alg) {
        return switch (alg) {
            case "RS384" -> "SHA384withRSA";
            case "RS512" -> "SHA512withRSA";
            default -> "SHA256withRSA";
        };
    }

    private static String base64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
