package com.chua.starter.logger.event;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.util.Map;

/**
 * 日志事件模型：客户端采集 → 传输 → 服务端存储 → 查询/推送 的统一载体。
 *
 * <p>忽略未知字段：新版本客户端向旧版本服务端推送新增字段时，旧服务端不因
 * 未知属性反序列化失败而丢弃整批事件。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Data
@NoArgsConstructor
@Accessors(chain = true)
@JsonIgnoreProperties(ignoreUnknown = true)
public class LoggerEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 事件时间戳（毫秒）
     */
    private long ts;

    /**
     * 应用名
     */
    private String app;

    /**
     * 实例标识（pid@host）
     */
    private String instance;

    /**
     * 级别：TRACE/DEBUG/INFO/WARN/ERROR
     */
    private String level;

    /**
     * 线程名
     */
    private String thread;

    /**
     * logger 名
     */
    private String logger;

    /**
     * 链路追踪标识（可空）：服务端采集取自 MDC 的 traceId；普通 HTTP ingest
     * 会清除此字段，浏览器 SDK 请求阶段由专用 trace API 写入
     */
    private String traceId;

    /** SkyWalking trace identifier, distinct from the Logger request traceId. */
    private String skywalkingTraceId;

    /** SkyWalking segment identifier when the agent context is available. */
    private String skywalkingSegmentId;

    /** SkyWalking span identifier when the agent context is available. */
    private String skywalkingSpanId;

    /**
     * OpenTelemetry trace identifier（32 位小写 hex），与 Logger 自有 traceId、
     * SkyWalking 标识分开存放；来自 {@code opentelemetry} 的 TraceContextProvider。
     */
    private String otelTraceId;

    /** OpenTelemetry span identifier（16 位小写 hex）。 */
    private String otelSpanId;

    /**
     * 格式化后的消息
     */
    private String message;

    /**
     * 异常堆栈（可空）
     */
    private String stacktrace;

    /**
     * MDC 上下文（可空）
     */
    private Map<String, String> mdc;
}
