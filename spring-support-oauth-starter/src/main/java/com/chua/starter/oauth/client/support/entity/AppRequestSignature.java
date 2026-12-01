package com.chua.starter.oauth.client.support.entity;

/**
 * 应用请求 HMAC 契约。
 *
 * @author CH
 * @deprecated 使用 {@link com.chua.starter.common.support.signature.AppRequestSignature}；
 * 本类仅保留旧 FQN，算法委派到 common，避免两套实现。
 */
@Deprecated
public final class AppRequestSignature {
    private AppRequestSignature() {
    }

    /**
     * 生成 v1 签名。
     *
     * @param key    应用标识
     * @param secret 应用密钥
     * @param method 原业务请求方法
     * @param path   原业务请求 URI 路径
     * @param query  未解码的原始查询串，无问号
     * @param body   原始业务请求体
     * @param time   毫秒时间戳
     * @param nonce  一次性随机值
     * @return 小写十六进制 HMAC-SHA256
     * @deprecated 使用 common 的 {@link AppRequestSignature#sign}
     */
    @Deprecated
    public static String sign(String key, String secret, String method, String path,
                              String query, String body, String time, String nonce) {
        return com.chua.starter.common.support.signature.AppRequestSignature
                .sign(key, secret, method, path, query, body, time, nonce);
    }
}
