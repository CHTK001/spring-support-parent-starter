package com.chua.starter.inspur.support;

import java.io.IOException;
import java.util.Map;

/**
 * 出站认证提供者：为每个请求产出需要携带的认证头。
 *
 * <p>不同认证方式实现同一契约，调用方（{@link InspurCloudClient}）不感知具体协议：</p>
 * <ul>
 *   <li>{@link AkSkAuthProvider}：浪潮云 AK/SK 签名（{@code x-sign} 等 5 个头）；</li>
 *   <li>{@link BearerAuthProvider}：固定令牌（OIDC/JWT/CAS service token 等已换好的令牌）；</li>
 *   <li>{@link OAuth2ClientCredentialsProvider}：OAuth2 client_credentials 取令牌并缓存/刷新；</li>
 *   <li>JWT assertion（RS256 自签）、CAS ticket、SAML assertion 按同一契约扩展，业务侧无需改动。</li>
 * </ul>
 *
 * @author CH
 * @since 4.0.0.61
 */
public interface InspurAuthProvider {

    /**
     * 计算本次请求的认证头。
     *
     * @param method         HTTP 方法（大写）
     * @param uriToSign      已规范化的 uri（含排序后的 query），签名与发送共用
     * @param body           请求体（可空）
     * @return 需附加到请求的认证头
     * @throws IOException          IO 失败（如换取令牌失败）
     * @throws InterruptedException 线程中断
     */
    Map<String, String> headers(String method, String uriToSign, String body) throws IOException, InterruptedException;
}
