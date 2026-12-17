package com.chua.starter.inspur.support;

import com.chua.starter.auth.support.AkSkSigner;

import java.util.Map;

/**
 * 浪潮云 OpenAPI 签名器（AK/SK）。
 *
 * <p>签名口径的唯一实现已下沉到 {@link AkSkSigner}（{@code spring-support-auth-starter}），
 * 本类只保留浪潮模块的稳定入口，避免同一能力出现两份实现。</p>
 *
 * <p>最终请求头：{@code x-sign-algorithm}、{@code x-secret-id}(AK)、{@code x-time}、{@code x-random}、{@code x-sign}。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public final class InspurCloudSigner {

    /**
     * 签名算法：MD5。
     */
    public static final String ALGORITHM_MD5 = AkSkSigner.ALGORITHM_MD5;
    /**
     * 签名算法：SHA1。
     */
    public static final String ALGORITHM_SHA1 = AkSkSigner.ALGORITHM_SHA1;
    /**
     * 签名算法：SHA256。
     */
    public static final String ALGORITHM_SHA256 = AkSkSigner.ALGORITHM_SHA256;

    /**
     * 请求头：签名值。
     */
    public static final String HEADER_SIGN = AkSkSigner.HEADER_SIGN;
    /**
     * 请求头：AK。
     */
    public static final String HEADER_SECRET_ID = AkSkSigner.HEADER_SECRET_ID;
    /**
     * 请求头：13 位毫秒时间戳。
     */
    public static final String HEADER_TIME = AkSkSigner.HEADER_TIME;
    /**
     * 请求头：随机串。
     */
    public static final String HEADER_RANDOM = AkSkSigner.HEADER_RANDOM;
    /**
     * 请求头：算法名。
     */
    public static final String HEADER_ALGORITHM = AkSkSigner.HEADER_ALGORITHM;

    private InspurCloudSigner() {
    }

    /**
     * 生成签名请求头（x-sign 与其余四个头）。
     *
     * @param accessKey AK
     * @param secretKey SK
     * @param method    HTTP 方法（GET/POST…）
     * @param uri       绝对路径（不含 host 与 query）
     * @param query     查询/表单参数（可空）
     * @param body      请求体字符串（可空）
     * @param algorithm 算法（MD5/SHA1/SHA256，空按 MD5）
     * @return 需放入请求头的键值
     */
    public static Map<String, String> sign(String accessKey, String secretKey, String method, String uri,
                                           Map<String, ?> query, String body, String algorithm) {
        return AkSkSigner.sign(accessKey, secretKey, method, uri, query, body, algorithm);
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
        return AkSkSigner.signature(secretKey, method, uri, query, body, algorithm, xTime, xRandom);
    }

    /**
     * 构造待签的完整串（uri + 排序后的 query）。
     *
     * @param uri   绝对路径
     * @param query 查询参数（可空）
     * @return uriToSign
     */
    public static String canonicalUri(String uri, Map<String, ?> query) {
        return AkSkSigner.canonicalUri(uri, query);
    }

    /**
     * MD5 十六进制（小写）。
     *
     * @param text 文本
     * @return 十六进制
     */
    public static String md5Hex(String text) {
        return AkSkSigner.md5Hex(text);
    }
}
