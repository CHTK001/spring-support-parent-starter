package com.chua.starter.apm.support.metric;

import org.springframework.http.HttpMethod;

import java.util.LinkedHashMap;
import java.util.Map;
import com.chua.common.support.utils.StringUtils;

/**
 * 一次系统指标接口调用。控制器从 HTTP 请求还原后交给当前 SPI 数据源处理。
 *
 * <p>{@code path} 不含 {@code /api/apm} 前缀，例如 {@code /stats}、
 * {@code /trace/{traceId}/waterfall}；查询串保留原始 {@code a=b&c=d} 形式，
 * 便于直接透传给 hotsport 后端。</p>
 *
 * @param method  HTTP 方法
 * @param path    接口路径（不含统一前缀）
 * @param query   原始查询串，可为 {@code null}
 * @param body    请求体，可为 {@code null} 或空数组
 * @param headers 需要透传的请求头（白名单过滤后）
 * @author CH
 * @since 4.0.0.42
 */
public record SystemMetricRequest(HttpMethod method, String path, String query,
                                  byte[] body, Map<String, String> headers) {

    /**
     * 规整构造：补齐缺省值并对请求头做防御性拷贝。
     *
     * @param method  HTTP 方法
     * @param path    接口路径
     * @param query   原始查询串
     * @param body    请求体
     * @param headers 请求头
     */
    public SystemMetricRequest {
        if (method == null) {
            method = HttpMethod.GET;
        }
        if (StringUtils.isEmpty(path)) {
            path = "/";
        }
        headers = headers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(headers);
    }

    /**
     * 根据查询参数构造可拼接的 URL 尾串。
     *
     * @return 例如 {@code ?a=b&c=d}，无查询参数时为空串
     */
    public String querySuffix() {
        return StringUtils.isEmpty(query) ? "" : "?" + query;
    }
}
