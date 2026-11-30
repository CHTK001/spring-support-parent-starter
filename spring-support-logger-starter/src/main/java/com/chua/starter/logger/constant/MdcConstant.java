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
     * 追踪-标识
     */
    public static final String TRACE_ID = "traceId";

    /** SkyWalking trace id；与 Logger 自有 traceId 分开存放。 */
    public static final String SKYWALKING_TRACE_ID = "skywalkingTraceId";

    /** SkyWalking segment id。 */
    public static final String SKYWALKING_SEGMENT_ID = "skywalkingSegmentId";

    /** SkyWalking span id。 */
    public static final String SKYWALKING_SPAN_ID = "skywalkingSpanId";

    /**
     * 用户标识
     */
    public static final String USER_ID = "userId";

    /**
     * 请求IP
     */
    public static final String REQUEST_IP = "requestIp";
}
