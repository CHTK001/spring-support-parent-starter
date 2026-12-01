package com.chua.starter.oauth.client.support.signature;

import com.chua.starter.common.support.signature.AppRequestSignature;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * AK/SK 请求签名器（oauth 客户端 SDK）。
 *
 * <p>调用方配置 AK/SK 后，对每个外发请求生成 {@code X-Ak / X-Time / X-Random / X-Sign}
 * 四个头；SK 不出网。服务端按 AK 查台账、重建同一规范化串并验签，同时校验时间窗与 nonce 防重放。</p>
 *
 * <p>签名算法与 oauth 握手共用 {@link AppRequestSignature}（oauth-app-v1），
 * 客户端和服务端不得各自实现。</p>
 *
 * @author CH
 * @since 4.0.0.60
 */
public final class AkSkSigner {

    /**
     * AccessKeyId 请求头。
     */
    public static final String HEADER_AK = "X-Ak";

    /**
     * 毫秒时间戳请求头。
     */
    public static final String HEADER_TIME = "X-Time";

    /**
     * 一次性随机值请求头。
     */
    public static final String HEADER_NONCE = "X-Random";

    /**
     * 签名请求头。
     */
    public static final String HEADER_SIGN = "X-Sign";

    private AkSkSigner() {
    }

    /**
     * 生成签名头。
     *
     * @param ak     AccessKeyId
     * @param sk     SecretAccessKey
     * @param method 请求方法
     * @param path   请求路径（不含 query）
     * @param query  原始查询串（可空）
     * @param body   原始请求体（可空）
     * @return 请求头（按写入顺序）
     */
    public static Map<String, String> sign(String ak, String sk, String method, String path,
                                           String query, String body) {
        String time = Long.toString(System.currentTimeMillis());
        String nonce = UUID.randomUUID().toString();
        String signature = AppRequestSignature.sign(ak, sk, method, path, query, body, time, nonce);
        Map<String, String> headers = new LinkedHashMap<>(4);
        headers.put(HEADER_AK, ak);
        headers.put(HEADER_TIME, time);
        headers.put(HEADER_NONCE, nonce);
        headers.put(HEADER_SIGN, signature);
        return headers;
    }
}
