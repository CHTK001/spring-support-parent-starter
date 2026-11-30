package com.chua.starter.common.support.http;

import java.util.List;
import java.util.Map;

/**
 * 一次 HTTP 调用的原始结果：状态码、响应头、响应体。
 *
 * <p>与 {@link ChannelHttp#postJson} 这类「非 2xx 直接抛异常」的入口不同，
 * 本结果保留真实状态码：调用方按业务判断成败（网关错误页、鉴权失败、限流都可能是
 * 业务需要读取的响应），网络层失败才由 {@link ChannelHttpException} 表达。</p>
 *
 * @param status   HTTP 状态码
 * @param headers  响应头（名 → 值列表），非 null
 * @param body     响应体，可为 null
 * @author CH
 * @since 4.0.0.56
 * @see HttpClientInvoker
 */
public record HttpResult(int status, Map<String, List<String>> headers, String body) {

    /**
     * 规整入参：响应头做防御性拷贝。
     *
     * @param status  HTTP 状态码
     * @param headers 响应头
     * @param body    响应体
     */
    public HttpResult {
        headers = headers == null ? Map.of() : Map.copyOf(headers);
    }

    /**
     * 是否 2xx。
     *
     * @return true 表示 2xx
     */
    public boolean successful() {
        return status >= 200 && status < 300;
    }

    /**
     * 取首个同名响应头（忽略大小写）。
     *
     * @param name 头名
     * @return 首个头值，未命中返回 null
     */
    public String header(String name) {
        if (name == null) {
            return null;
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)
                    && entry.getValue() != null && !entry.getValue().isEmpty()) {
                return entry.getValue().getFirst();
            }
        }
        return null;
    }
}
