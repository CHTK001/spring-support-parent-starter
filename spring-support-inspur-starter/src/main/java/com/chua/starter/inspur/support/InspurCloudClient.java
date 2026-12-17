package com.chua.starter.inspur.support;

import com.chua.common.support.network.client.ClientResponse;
import com.chua.common.support.network.client.HttpClientBuilder;
import com.chua.common.support.network.client.HttpClientFactory;
import com.chua.common.support.network.http.HttpMethod;
import com.chua.starter.auth.support.AkSkAuthProvider;
import com.chua.starter.auth.support.RequestAuthProvider;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * 浪潮云 OpenAPI 客户端。
 *
 * <p>只做「出站调用」：按 {@link RequestAuthProvider} 为每个请求补充认证信息后调用对方 OpenAPI；
 * 不涉及登录/会话。HTTP 走项目统一门面 {@link HttpClientFactory}（可复用连接池、拦截器、代理与超时口径），
 * 不再直接使用 {@code java.net.http}。</p>
 *
 * <p>认证方式统一由 {@code spring-support-auth-starter} 提供（本模块不重复实现）：</p>
 * <ul>
 *   <li>{@link AkSkAuthProvider}：浪潮云 AK/SK 签名（默认）；</li>
 *   <li>{@code OAuth2ClientCredentialsProvider}：OAuth2 client_credentials（OIDC 同源）；</li>
 *   <li>{@code JwtAssertionClientCredentialsProvider}：JWT assertion 换令牌；</li>
 *   <li>{@code BearerAuthProvider}：已换好的 JWT / CAS service token。</li>
 * </ul>
 *
 * <pre>
 * InspurCloudClient client = new InspurCloudClient("https://iam.inspurcloudapi.com", ak, sk);
 * InspurCloudResponse resp = client.get("/auth/v1/policies/testPolicyId",
 *         Map.of("name", "policy1", "description", "策略1"));
 * </pre>
 *
 * @author CH
 * @since 4.0.0.61
 */
public class InspurCloudClient {

    /**
     * 默认超时。
     */
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    private final String baseUrl;
    private final RequestAuthProvider authProvider;
    private final Duration timeout;

    /**
     * AK/SK 认证（默认算法 MD5）+ 默认超时。
     *
     * @param baseUrl 服务地址
     * @param accessKey AK
     * @param secretKey SK
     */
    public InspurCloudClient(String baseUrl, String accessKey, String secretKey) {
        this(baseUrl, new AkSkAuthProvider(accessKey, secretKey));
    }

    /**
     * 自定义认证提供者 + 默认超时。
     *
     * @param baseUrl       服务地址
     * @param authProvider  认证提供者
     */
    public InspurCloudClient(String baseUrl, RequestAuthProvider authProvider) {
        this(baseUrl, authProvider, DEFAULT_TIMEOUT);
    }

    /**
     * 完整构造。
     *
     * @param baseUrl      服务地址
     * @param authProvider 认证提供者
     * @param timeout      连接/读取超时
     */
    public InspurCloudClient(String baseUrl, RequestAuthProvider authProvider, Duration timeout) {
        this.baseUrl = stripTrailingSlash(Objects.requireNonNull(baseUrl, "baseUrl"));
        this.authProvider = Objects.requireNonNull(authProvider, "authProvider");
        this.timeout = timeout == null ? DEFAULT_TIMEOUT : timeout;
    }

    /**
     * GET 请求。
     *
     * @param path  绝对路径
     * @param query 查询参数（可空）
     * @return 响应
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    public InspurCloudResponse get(String path, Map<String, ?> query) throws IOException, InterruptedException {
        return request("GET", path, query, null);
    }

    /**
     * POST JSON 请求。
     *
     * @param path 绝对路径
     * @param body 请求体（JSON 字符串，可空）
     * @return 响应
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    public InspurCloudResponse post(String path, String body) throws IOException, InterruptedException {
        return request("POST", path, null, body);
    }

    /**
     * 通用请求：规范化 → 认证头 → 发送 → 封装响应。
     *
     * @param method HTTP 方法
     * @param path   绝对路径（不含 host 与 query）
     * @param query  查询参数（可空）
     * @param body   请求体（可空）
     * @return 响应
     * @throws IOException          IO 失败
     * @throws InterruptedException 线程中断
     */
    public InspurCloudResponse request(String method, String path, Map<String, ?> query, String body)
            throws IOException, InterruptedException {
        String upperMethod = method.toUpperCase(java.util.Locale.ROOT);
        Map<String, Object> encodedQuery = encodeQuery(query);
        // 签名与发送共用同一个规范化串
        String uriToSign = InspurCloudSigner.canonicalUri(path, encodedQuery);
        Map<String, String> authHeaders;
        try {
            authHeaders = authProvider.headers(upperMethod, uriToSign, body);
        } catch (IOException | InterruptedException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("认证头生成失败: " + e.getMessage(), e);
        }

        HttpClientBuilder builder = HttpClientFactory.of(baseUrl + uriToSign)
                .method(HttpMethod.valueOf(upperMethod))
                .connectTimeout(timeout.toMillis())
                .readTimeout(timeout.toMillis());
        authHeaders.forEach(builder::header);
        if (body != null) {
            builder.json().body(body);
        }
        ClientResponse response = builder.execute();
        return new InspurCloudResponse(response.getStatusCode(), response.getBodyString(), response);
    }

    /**
     * 查询参数编码：先编码，再交给规范化器排序。
     *
     * @param query 原始参数
     * @return 编码后的参数
     */
    private Map<String, Object> encodeQuery(Map<String, ?> query) {
        if (query == null || query.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> encoded = new LinkedHashMap<>();
        query.forEach((k, v) -> {
            if (k == null) {
                return;
            }
            encoded.put(URLEncoder.encode(k, StandardCharsets.UTF_8),
                    v == null ? "" : URLEncoder.encode(String.valueOf(v), StandardCharsets.UTF_8));
        });
        return encoded;
    }

    private static String stripTrailingSlash(String value) {
        String v = value.trim();
        while (v.endsWith("/")) {
            v = v.substring(0, v.length() - 1);
        }
        return v;
    }

    /**
     * 浪潮云 OpenAPI 响应。
     *
     * @param status HTTP 状态码
     * @param body   响应正文
     * @param raw    统一门面的原始响应（用于取响应头）
     */
    public record InspurCloudResponse(int status, String body, ClientResponse raw) {

        /**
         * 是否 2xx。
         *
         * @return 2xx 返回 true
         */
        public boolean success() {
            return status >= 200 && status < 300;
        }

        /**
         * 取响应头。
         *
         * @param name 头名（大小写不敏感）
         * @return 头值，缺失返回 null
         */
        public String header(String name) {
            return raw == null ? null : raw.getHeader(name);
        }
    }
}
