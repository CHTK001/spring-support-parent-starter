package com.chua.starter.oauth.client.support.signature;

import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * AK/SK 请求签名拦截器。
 *
 * <p>对 RestTemplate 的每个请求按实际方法 / 路径 / 查询串 / 请求体签名，
 * 附加 {@code X-Ak / X-Time / X-Random / X-Sign}。未配置或未启用时直接放行。</p>
 *
 * @author CH
 * @since 4.0.0.60
 */
public class AkSkRequestInterceptor implements ClientHttpRequestInterceptor {

    private final AkSkClientProperties properties;

    /**
     * 构造拦截器。
     *
     * @param properties 客户端配置
     */
    public AkSkRequestInterceptor(AkSkClientProperties properties) {
        this.properties = properties;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body,
                                        ClientHttpRequestExecution execution) throws IOException {
        if (!properties.available()) {
            return execution.execute(request, body);
        }
        String path = request.getURI().getRawPath();
        String query = request.getURI().getRawQuery();
        String bodyText = body == null ? "" : new String(body, StandardCharsets.UTF_8);
        Map<String, String> headers = AkSkSigner.sign(properties.getAk(), properties.getSk(),
                request.getMethod().name(), path == null ? "/" : path, query, bodyText);
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            request.getHeaders().set(entry.getKey(), entry.getValue());
        }
        return execution.execute(request, body);
    }
}
