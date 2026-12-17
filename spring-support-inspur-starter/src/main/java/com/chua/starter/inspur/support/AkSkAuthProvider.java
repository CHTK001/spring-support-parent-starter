package com.chua.starter.inspur.support;

import java.util.Map;
import java.util.Objects;

/**
 * 浪潮云 AK/SK 签名认证（{@code x-sign/x-secret-id/x-time/x-random/x-sign-algorithm}）。
 *
 * <p>签名口径见 {@link InspurCloudSigner}；SK 只在本地参与摘要，不出现在请求里。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public class AkSkAuthProvider implements InspurAuthProvider {

    private final String accessKey;
    private final String secretKey;
    private final String algorithm;

    /**
     * 默认算法 MD5。
     *
     * @param accessKey AK
     * @param secretKey SK
     */
    public AkSkAuthProvider(String accessKey, String secretKey) {
        this(accessKey, secretKey, InspurCloudSigner.ALGORITHM_MD5);
    }

    /**
     * 指定算法。
     *
     * @param accessKey AK
     * @param secretKey SK
     * @param algorithm MD5/SHA1/SHA256
     */
    public AkSkAuthProvider(String accessKey, String secretKey, String algorithm) {
        this.accessKey = Objects.requireNonNull(accessKey, "accessKey");
        this.secretKey = Objects.requireNonNull(secretKey, "secretKey");
        this.algorithm = algorithm;
    }

    @Override
    public Map<String, String> headers(String method, String uriToSign, String body) {
        // uriToSign 已含排序后的 query；签名器内部会再按同一规则规范化，结果一致
        int idx = uriToSign.indexOf('?');
        String uri = idx < 0 ? uriToSign : uriToSign.substring(0, idx);
        Map<String, Object> query = idx < 0 ? Map.of() : parseQuery(uriToSign.substring(idx + 1));
        return InspurCloudSigner.sign(accessKey, secretKey, method, uri, query, body, algorithm);
    }

    private Map<String, Object> parseQuery(String queryString) {
        Map<String, Object> query = new java.util.LinkedHashMap<>();
        if (queryString == null || queryString.isBlank()) {
            return query;
        }
        for (String pair : queryString.split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0) {
                query.put(pair, "");
            } else {
                query.put(pair.substring(0, eq), pair.substring(eq + 1));
            }
        }
        return query;
    }
}
