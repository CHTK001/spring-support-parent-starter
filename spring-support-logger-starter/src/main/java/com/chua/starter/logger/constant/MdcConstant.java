package com.chua.starter.logger.constant;

/**
 * MDC 链路追踪常量
 * <p>
 * 定义 MDC（Mapped Diagnostic 上下文）相关的常量，用于统一管理链路追踪的 Key 和 头部 名称。
 * </p>
 *
 * @since 2025-12-08
 * @author CH
 */
public class MdcConstant {

    /**
     * x-追踪-标识
     */
    public static final String X_TRACE_ID = "x-trace-id";

    /**
     * x-父追踪-标识：发起方 traceId，接收方据此把本方 traceId 挂到父链路下。
     */
    public static final String X_PARENT_TRACE_ID = "x-parent-trace-id";

    /**
     * 追踪-标识
     */
    public static final String TRACE_ID = "traceId";

    /**
     * 父追踪-标识：提交任务/发起请求时的 traceId；与当前 {@link #TRACE_ID} 成对透传。
     */
    public static final String PARENT_TRACE_ID = "parentTraceId";

    /** SkyWalking trace id；与 Logger 自有 traceId 分开存放。 */
    public static final String SKYWALKING_TRACE_ID = "skywalkingTraceId";

    /** SkyWalking segment id。 */
    public static final String SKYWALKING_SEGMENT_ID = "skywalkingSegmentId";

    /** SkyWalking span id。 */
    public static final String SKYWALKING_SPAN_ID = "skywalkingSpanId";

    /** OpenTelemetry trace id（32 位小写 hex）；与 Logger 自有 traceId、SkyWalking 标识分开存放。 */
    public static final String OTEL_TRACE_ID = "otelTraceId";

    /** OpenTelemetry span id（16 位小写 hex）。 */
    public static final String OTEL_SPAN_ID = "otelSpanId";

    /**
     * 用户标识
     */
    public static final String USER_ID = "userId";

    /**
     * 请求IP
     */
    public static final String REQUEST_IP = "requestIp";
}
