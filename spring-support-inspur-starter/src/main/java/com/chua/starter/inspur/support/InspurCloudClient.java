package com.chua.starter.inspur.support;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 浪潮云 OpenAPI 客户端（AK/SK 签名）。
 *
 * <p>只做「出站调用」：按 {@link InspurCloudSigner} 对每个请求签名并携带
 * {@code x-sign/x-secret-id/x-time/x-random/x-sign-algorithm} 调对方 OpenAPI；
 * 不涉及登录/会话。SK 只在服务端使用，禁止下发前端。</p>
 *
 * <p>用法：</p>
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
    private final String accessKey;
    private final String secretKey;
    private final String algorithm;
    private final Duration timeout;
    private final HttpClient httpClient;

    /**
     * 以默认算法（MD5）与默认超时构造客户端。
     *
     * @param baseUrl 服务地址，如 {@code https://iam.inspurcloudapi.com}
     * @param accessKey AK
     * @param secretKey SK
     */
    public InspurCloudClient(String baseUrl, String accessKey, String secretKey) {
        this(baseUrl, accessKey, secretKey, InspurCloudSigner.ALGORITHM_MD5, DEFAULT_TIMEOUT);
    }

    /**
     * 完整构造。
     *
     * @param baseUrl   服务地址
     * @param accessKey AK
     * @param secretKey SK
     * @param algorithm 签名算法（MD5/SHA1/SHA256）
     * @param timeout   超时
     */
    public InspurCloudClient(String baseUrl, String accessKey, String secretKey, String algorithm, Duration timeout) {
        this.baseUrl = stripTrailingSlash(Objects.requireNonNull(baseUrl, "baseUrl"));
        this.accessKey = Objects.requireNonNull(accessKey, "accessKey");
        this.secretKey = Objects.requireNonNull(secretKey, "secretKey");
        this.algorithm = algorithm;
        this.timeout = timeout == null ? DEFAULT_TIMEOUT : timeout;
        this.httpClient = HttpClient.newBuilder().connectTimeout(this.timeout).build();
    }

    /**
     * GET 请求。
     *
     * @param path  绝对路径
     * @param query 查询参数（可空）
     * @return 响应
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
     */
    public InspurCloudResponse post(String path, String body) throws IOException, InterruptedException {
        return request("POST", path, null, body);
    }

    /**
     * 通用请求：签名、发送、返回状态与正文。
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
        Map<String, Object> encodedQuery = encodeQuery(query);
        Map<String, String> signHeaders = InspurCloudSigner.sign(accessKey, secretKey, method, path,
                encodedQuery, body, algorithm);
        // 签名用的规范化串与真正发送的 URL 必须完全一致
        String url = baseUrl + InspurCloudSigner.canonicalUri(path, encodedQuery);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(timeout);
        signHeaders.forEach(builder::header);
        if (body == null) {
            builder.method(method.toUpperCase(java.util.Locale.ROOT), HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json;charset=UTF-8");
            builder.method(method.toUpperCase(java.util.Locale.ROOT),
                    HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        HttpResponse<String> response = httpClient.send(builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return new InspurCloudResponse(response.statusCode(), response.body(), response.headers().map());
    }

    /**
     * 查询参数编码：保持「先编码再排序」，签名与发送使用同一份。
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
     * @param status  HTTP 状态码
     * @param body    响应正文
     * @param headers 响应头
     */
    public record InspurCloudResponse(int status, String body, Map<String, List<String>> headers) {

        /**
         * 是否 2xx。
         *
         * @return 2xx 返回 true
         */
        public boolean success() {
            return status >= 200 && status < 300;
        }

        /**
         * 取首个响应头。
         *
         * @param name 头名（大小写不敏感）
         * @return 头值，缺失返回 null
         */
        public String header(String name) {
            if (headers == null || name == null) {
                return null;
            }
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)
                        && entry.getValue() != null && !entry.getValue().isEmpty()) {
                    return entry.getValue().get(0);
                }
            }
            return null;
        }
    }
}
