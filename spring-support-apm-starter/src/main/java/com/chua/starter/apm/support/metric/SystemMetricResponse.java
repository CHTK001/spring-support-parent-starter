// [P3C A20 豁免] A20/A30/A31: 含日志/界面/SQL 字符串字面量等非业务魔法值场景，豁免。
package com.chua.starter.apm.support.metric;

import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 数据源返回的一次响应。控制器把它翻译成 HTTP 响应：
 * 普通接口写 {@code body}，SSE 实时流写 {@code streamBody}。
 *
 * @param status     HTTP 状态码
 * @param headers    响应头
 * @param body       普通响应体
 * @param streamBody 流式响应体（SSE / 大文件），非空时优先于 {@code body}
 * @author CH
 * @since 4.0.0.42
 */
public record SystemMetricResponse(int status, Map<String, String> headers,
                                   byte[] body, Consumer<OutputStream> streamBody) {

    /**
     * 规整构造：响应头做防御性拷贝，缺省补空映射。
     *
     * @param status     HTTP 状态码
     * @param headers    响应头
     * @param body       普通响应体
     * @param streamBody 流式响应体
     */
    public SystemMetricResponse {
        headers = headers == null ? new LinkedHashMap<>() : new LinkedHashMap<>(headers);
    }

    /**
     * 快捷构造：普通 JSON 响应。
     *
     * @param status 状态码
     * @param contentType 内容类型
     * @param body 响应体
     * @return 响应对象
     */
    public static SystemMetricResponse of(int status, String contentType, byte[] body) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", contentType);
        return new SystemMetricResponse(status, headers, body, null);
    }

    /**
     * 快捷构造：SSE 流式响应。
     *
     * @param contentType 内容类型
     * @param stream 流写入逻辑
     * @return 响应对象
     */
    public static SystemMetricResponse stream(String contentType, Consumer<OutputStream> stream) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", contentType);
        return new SystemMetricResponse(200, headers, null, stream);
    }
}
