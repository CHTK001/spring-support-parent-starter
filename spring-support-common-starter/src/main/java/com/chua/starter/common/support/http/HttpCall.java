package com.chua.starter.common.support.http;

import com.chua.common.support.network.invoker.InvocationRequest;

import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
/**
 * 一次 HTTP 调用的请求描述：方法、地址、头、体、超时。
 *
 * <p>本类只描述「要发什么」，不含连接池与客户端实例——那些是 {@link ChannelHttp}
 * 的职责。不可变：{@link #header(String, String)} / {@link #body(String)} /
 * {@link #timeout(Duration)} 都返回新实例，便于在共享的基准请求上派生变体。</p>
 *
 * <pre>{@code
 * HttpResult result = (HttpResult) httpInvoker.invoke(
 *         HttpCall.post("https://host/api/items", "{\"name\":\"a\"}")
 *                 .header("Authorization", "Bearer " + token)
 *                 .timeout(Duration.ofSeconds(10)));
 * }</pre>
 *
 * @param method  HTTP 方法，非空（空白时按 GET）
 * @param url     目标地址，非空
 * @param headers 请求头，非 null
 * @param body    请求体，null 表示无 body
 * @param timeout 单次请求超时，null 表示用传输层默认值
 * @author CH
 * @since 4.0.0.56
 * @see HttpClientInvoker
 */
public record HttpCall(String method, String url, Map<String, String> headers, String body, Duration timeout)
        implements InvocationRequest {

    /**
     * 规整入参：方法缺省为 GET，地址必填，头做防御性拷贝。
     *
     * @param method  HTTP 方法
     * @param url     目标地址
     * @param headers 请求头
     * @param body    请求体
     * @param timeout 超时
     */
    public HttpCall {
        method = method == null || method.isBlank() ? "GET" : method.trim();
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("HTTP 地址不能为空");
        }
        url = url.trim();
        headers = headers == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(headers));
    }

    /**
     * 创建 GET 请求。
     *
     * @param url 目标地址
     * @return 请求
     */
    public static HttpCall get(String url) {
        return new HttpCall("GET", url, null, null, null);
    }

    /**
     * 创建 POST 请求。
     *
     * @param url  目标地址
     * @param body 请求体
     * @return 请求
     */
    public static HttpCall post(String url, String body) {
        return new HttpCall("POST", url, null, body, null);
    }

    /**
     * 创建 PUT 请求。
     *
     * @param url  目标地址
     * @param body 请求体
     * @return 请求
     */
    public static HttpCall put(String url, String body) {
        return new HttpCall("PUT", url, null, body, null);
    }

    /**
     * 创建 DELETE 请求。
     *
     * @param url 目标地址
     * @return 请求
     */
    public static HttpCall delete(String url) {
        return new HttpCall("DELETE", url, null, null, null);
    }

    /**
     * 追加一个请求头（返回新实例）。
     *
     * @param name  头名，空白时忽略
     * @param value 头值，空白时忽略
     * @return 新的请求实例
     */
    public HttpCall header(String name, String value) {
        if (name == null || name.isBlank() || value == null || value.isBlank()) {
            return this;
        }
        Map<String, String> copy = new LinkedHashMap<>(headers);
        copy.put(name, value);
        return new HttpCall(method, url, copy, body, timeout);
    }

    /**
     * 设置请求体（返回新实例）。
     *
     * @param body 请求体，null 表示无 body
     * @return 新的请求实例
     */
    public HttpCall body(String body) {
        return new HttpCall(method, url, headers, body, timeout);
    }

    /**
     * 设置超时（返回新实例）。
     *
     * @param timeout 超时，null 表示用传输层默认值
     * @return 新的请求实例
     */
    public HttpCall timeout(Duration timeout) {
        return new HttpCall(method, url, headers, body, timeout);
    }
}
