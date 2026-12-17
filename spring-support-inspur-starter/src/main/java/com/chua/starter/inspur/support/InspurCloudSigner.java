package com.chua.starter.inspur.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * 浪潮云 OpenAPI 签名器（AK/SK）。
 *
 * <p>按浪潮云官方「签名机制」实现（{@code console1.cloud.inspur.com/document/iam/9-signate.html}）：</p>
 * <ol>
 *   <li>uriToSign：Query 与 Form 参数按参数名升序排序后拼成 {@code uri?k1=v1&k2=v2}（无参数则只有 uri）；</li>
 *   <li>headerToSign：{@code x-time + x-random + SK} 直接拼接（x-time 为 13 位毫秒时间戳）；</li>
 *   <li>bodyToSign：请求体字符串的 MD5 十六进制（无 body 按空串计算）；</li>
 *   <li>fullToSign：{@code httpMethod \n headerToSign \n uriToSign \n bodyToSign}；</li>
 *   <li>signature：对 fullToSign 按所选算法（sha1/md5/sha256）取十六进制，再 Base64 编码。</li>
 * </ol>
 *
 * <p>最终请求头：{@code x-sign-algorithm}、{@code x-secret-id}(AK)、{@code x-time}、{@code x-random}、{@code x-sign}。</p>
 *
 * <p>纯 Java 实现，无 Spring 依赖；调用方自行保管 SK，禁止下发到浏览器。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public final class InspurCloudSigner {

    /**
     * 签名算法：MD5。
     */
    public static final String ALGORITHM_MD5 = "MD5";
    /**
     * 签名算法：SHA1。
     */
    public static final String ALGORITHM_SHA1 = "SHA1";
    /**
     * 签名算法：SHA256。
     */
    public static final String ALGORITHM_SHA256 = "SHA256";

    /**
     * 请求头：签名值。
     */
    public static final String HEADER_SIGN = "x-sign";
    /**
     * 请求头：AK。
     */
    public static final String HEADER_SECRET_ID = "x-secret-id";
    /**
     * 请求头：13 位毫秒时间戳。
     */
    public static final String HEADER_TIME = "x-time";
    /**
     * 请求头：随机串。
     */
    public static final String HEADER_RANDOM = "x-random";
    /**
     * 请求头：算法名。
     */
    public static final String HEADER_ALGORITHM = "x-sign-algorithm";

    private static final SecureRandom RANDOM = new SecureRandom();

    private InspurCloudSigner() {
    }

    /**
     * 生成签名请求头（含 x-sign 与其余四个头）。
     *
     * @param accessKey AK
     * @param secretKey SK
     * @param method    HTTP 方法（GET/POST…）
     * @param uri       绝对路径（不含 host 与 query）
     * @param query     查询/表单参数（可空）；签名与发送必须使用同一份
     * @param body      请求体字符串（可空）
     * @param algorithm 算法（MD5/SHA1/SHA256，空按 MD5）
     * @return 需放入请求头的键值（保持顺序便于调试）
     */
    public static Map<String, String> sign(String accessKey, String secretKey, String method, String uri,
                                           Map<String, ?> query, String body, String algorithm) {
        Objects.requireNonNull(accessKey, "accessKey");
        Objects.requireNonNull(secretKey, "secretKey");
        String algo = normalizeAlgorithm(algorithm);
        String xTime = String.valueOf(System.currentTimeMillis());
        String xRandom = randomHex(32);
        String canonicalUri = canonicalUri(uri, query);
        String headerToSign = xTime + xRandom + secretKey;
        String bodyToSign = md5Hex(body == null ? "" : body);
        String fullToSign = method.toUpperCase(java.util.Locale.ROOT) + "\n" + headerToSign + "\n"
                + canonicalUri + "\n" + bodyToSign;
        String signature = base64OfHex(hashHex(fullToSign, algo));
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put(HEADER_ALGORITHM, algo);
        headers.put(HEADER_SECRET_ID, accessKey);
        headers.put(HEADER_TIME, xTime);
        headers.put(HEADER_RANDOM, xRandom);
        headers.put(HEADER_SIGN, signature);
        return headers;
    }

    /**
     * 按固定时间戳与随机串计算签名（用于复算官方测试向量与联调排障）。
     *
     * @param secretKey SK
     * @param method    HTTP 方法
     * @param uri       绝对路径
     * @param query     查询参数（可空）
     * @param body      请求体（可空）
     * @param algorithm 算法
     * @param xTime     13 位毫秒时间戳
     * @param xRandom   随机串
     * @return Base64 签名值
     */
    public static String signature(String secretKey, String method, String uri, Map<String, ?> query, String body,
                                   String algorithm, String xTime, String xRandom) {
        String algo = normalizeAlgorithm(algorithm);
        String headerToSign = xTime + xRandom + secretKey;
        String bodyToSign = md5Hex(body == null ? "" : body);
        String fullToSign = method.toUpperCase(java.util.Locale.ROOT) + "\n" + headerToSign + "\n"
                + canonicalUri(uri, query) + "\n" + bodyToSign;
        return base64OfHex(hashHex(fullToSign, algo));
    }

    /**
     * 构造待签的完整字符串（uri + 排序后的 query），签名与请求 URL 必须共用它。
     *
     * @param uri   绝对路径
     * @param query 查询参数（可空）
     * @return uriToSign
     */
    public static String canonicalUri(String uri, Map<String, ?> query) {
        String path = uri == null ? "" : uri;
        if (query == null || query.isEmpty()) {
            return path;
        }
        TreeMap<String, Object> sorted = new TreeMap<>();
        query.forEach((k, v) -> {
            if (k != null) {
                sorted.put(k, v);
            }
        });
        if (sorted.isEmpty()) {
            return path;
        }
        StringBuilder sb = new StringBuilder(path).append('?');
        boolean first = true;
        for (Map.Entry<String, Object> entry : sorted.entrySet()) {
            if (!first) {
                sb.append('&');
            }
            first = false;
            sb.append(entry.getKey()).append('=').append(entry.getValue() == null ? "" : entry.getValue());
        }
        return sb.toString();
    }

    /**
     * MD5 十六进制（小写）。
     *
     * @param text 文本
     * @return 十六进制串
     */
    public static String md5Hex(String text) {
        return hex(digest("MD5", text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String hashHex(String text, String algorithm) {
        return hex(digest(javaAlgorithm(algorithm), text.getBytes(StandardCharsets.UTF_8)));
    }

    private static String javaAlgorithm(String algorithm) {
        return switch (algorithm) {
            case ALGORITHM_SHA1 -> "SHA-1";
            case ALGORITHM_SHA256 -> "SHA-256";
            default -> "MD5";
        };
    }

    private static String normalizeAlgorithm(String algorithm) {
        if (algorithm == null || algorithm.isBlank()) {
            return ALGORITHM_MD5;
        }
        String upper = algorithm.trim().toUpperCase(java.util.Locale.ROOT).replace("-", "");
        return switch (upper) {
            case ALGORITHM_SHA1, "SHA" -> ALGORITHM_SHA1;
            case ALGORITHM_SHA256 -> ALGORITHM_SHA256;
            default -> ALGORITHM_MD5;
        };
    }

    private static byte[] digest(String algorithm, byte[] data) {
        try {
            return MessageDigest.getInstance(algorithm).digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 缺少摘要算法: " + algorithm, e);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static String base64OfHex(String hexText) {
        return Base64.getEncoder().encodeToString(hexText.getBytes(StandardCharsets.UTF_8));
    }

    private static String randomHex(int length) {
        byte[] bytes = new byte[length / 2];
        RANDOM.nextBytes(bytes);
        String hex = hex(bytes);
        return hex.length() > length ? hex.substring(0, length) : hex;
    }
}
