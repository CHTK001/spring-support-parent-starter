package com.chua.starter.common.support.signature;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/**
 * 应用请求 HMAC 签名契约（AK/SK 共用）。
 *
 * <p>字段以 UTF-8 字节长度分隔，保留查询参数顺序与重复值，避免分隔符歧义。
 * 客户端与服务端必须使用同一实现：签名串为
 * {@code oauth-app-v1 :len:key :len:method :len:path :len:query :len:bodyHash :len:time :len:nonce}，
 * 其中 {@code bodyHash} 是原始请求体的 SHA-256 十六进制。</p>
 *
 * <p>本类只依赖 JDK，放在 common 供账号模块（AK/SK 台账）与 oauth 客户端（签名 SDK）共用；
 * oauth 客户端的同名类已改为委派本类，保留旧 FQN 仅为兼容。</p>
 *
 * @author CH
 * @since 4.0.0.60
 */
public final class AppRequestSignature {

    /**
     * 签名算法版本前缀。
     */
    public static final String VERSION = "oauth-app-v1";

    private AppRequestSignature() {
    }

    /**
     * 生成签名（小写十六进制 HMAC-SHA256）。
     *
     * @param key    AccessKeyId
     * @param secret SecretAccessKey
     * @param method 请求方法
     * @param path   请求路径（不含 query）
     * @param query  未解码的原始查询串，无问号
     * @param body   原始请求体
     * @param time   毫秒时间戳
     * @param nonce  一次性随机值
     * @return 小写十六进制签名
     */
    public static String sign(String key, String secret, String method, String path,
                              String query, String body, String time, String nonce) {
        validate(key, secret, method, path, time, nonce);
        try {
            String bodyHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((body == null ? "" : body).getBytes(StandardCharsets.UTF_8)));
            String canonical = VERSION + field(key) + field(method.toUpperCase(Locale.ROOT))
                    + field(path) + field(query == null ? "" : query) + field(bodyHash)
                    + field(time) + field(nonce);
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("应用签名算法不可用", exception);
        }
    }

    /**
     * 常量时间验签。
     *
     * @param key       AccessKeyId
     * @param secret    SecretAccessKey
     * @param method    请求方法
     * @param path      请求路径
     * @param query     原始查询串
     * @param body      原始请求体
     * @param time      毫秒时间戳
     * @param nonce     一次性随机值
     * @param signature 客户端签名（64 位十六进制）
     * @return true 表示签名一致
     */
    public static boolean verify(String key, String secret, String method, String path,
                                 String query, String body, String time, String nonce, String signature) {
        if (signature == null || !signature.matches("[a-fA-F0-9]{64}")) {
            return false;
        }
        String expected;
        try {
            expected = sign(key, secret, method, path, query, body, time, nonce);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        return MessageDigest.isEqual(HexFormat.of().parseHex(expected), HexFormat.of().parseHex(signature));
    }

    /**
     * 参数校验。
     *
     * @param key    AccessKeyId
     * @param secret SecretAccessKey
     * @param method 请求方法
     * @param path   请求路径
     * @param time   毫秒时间戳
     * @param nonce  一次性随机值
     */
    private static void validate(String key, String secret, String method, String path,
                                 String time, String nonce) {
        if (key == null || key.isBlank() || secret == null || secret.isBlank()
                || method == null || !method.matches("[A-Za-z]+")
                || path == null || !path.startsWith("/") || path.contains("?") || path.contains("#")
                || time == null || nonce == null || !nonce.matches("[A-Za-z0-9_-]{16,128}")) {
            throw new IllegalArgumentException("应用签名参数不完整或格式错误");
        }
    }

    /**
     * 字段加无歧义字节长度前缀。
     *
     * @param value 字段值
     * @return 带长度前缀的字段
     */
    private static String field(String value) {
        return ":" + value.getBytes(StandardCharsets.UTF_8).length + ":" + value;
    }
}
