package com.chua.starter.auth.support;

import java.util.Map;

/**
 * 出站认证提供者：为每个请求产出需要携带的认证头。
 *
 * <p>不同认证方式实现同一契约，调用方不感知具体协议：AK/SK 每请求签名；OAuth2/OIDC 先取令牌再带
 * {@code Authorization: Bearer}；CAS/SAML 换得的 service token 同样按 Bearer 携带。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public interface RequestAuthProvider {

    /**
     * 计算本次请求的认证头。
     *
     * @param method    HTTP 方法（大写）
     * @param uriToSign 规范化后的 uri（含排序 query）；签名类实现必须与发送 URL 完全一致
     * @param body      请求体（可空）
     * @return 需附加到请求的认证头
     * @throws Exception 换取令牌/签名失败
     */
    Map<String, String> headers(String method, String uriToSign, String body) throws Exception;
}
