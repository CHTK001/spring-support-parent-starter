package com.chua.starter.logger.context;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.trace.TraceContextProvider;
import com.chua.common.support.trace.TraceContextSnapshot;
import com.chua.starter.logger.constant.MdcConstant;
import org.slf4j.MDC;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Logger 的可选 SkyWalking 上下文入口，不依赖 Agent toolkit。
 *
 * <p>只在生产线程读取活动上下文；异步消费者仅复制事件已有的 MDC。
 * SPI 与 Agent 读取失败均隔离，读取过程中的内部日志不得递归采集上下文。</p>
 */
public final class SkywalkingTraceContext {

    private static final String PROVIDER_NAME = "skywalking";
    private static final ThreadLocal<Boolean> CAPTURING = new ThreadLocal<>();

    private SkywalkingTraceContext() {
    }

    /**
     * 请求入口或日志生产点刷新 MDC；无活动上下文时清除可能继承的旧 span。
     */
    public static void captureIfAvailable() {
        if (Boolean.TRUE.equals(CAPTURING.get())) {
            return;
        }
        try {
            CAPTURING.set(Boolean.TRUE);
            TraceContextSnapshot context = readCurrent();
            MDC.remove(MdcConstant.SKYWALKING_TRACE_ID);
            MDC.remove(MdcConstant.SKYWALKING_SEGMENT_ID);
            MDC.remove(MdcConstant.SKYWALKING_SPAN_ID);
            if (context != null) {
                MDC.put(MdcConstant.SKYWALKING_TRACE_ID, context.traceId());
                MDC.put(MdcConstant.SKYWALKING_SEGMENT_ID, context.segmentId());
                MDC.put(MdcConstant.SKYWALKING_SPAN_ID, context.spanId());
            }
        } catch (Throwable ignored) {
            // 可选能力不可用时不得影响业务请求或日志。
        } finally {
            CAPTURING.remove();
        }
    }

    /**
     * 复制事件上下文，不读取当前线程的 Agent 状态。
     *
     * @param eventMdc 日志框架在生产线程保存的 MDC
     * @return 独立副本，无上下文时为 null
     */
    public static Map<String, String> snapshotForEvent(Map<String, String> eventMdc) {
        return eventMdc == null || eventMdc.isEmpty() ? null : new LinkedHashMap<>(eventMdc);
    }

    /**
     * Log4j2 同步事件按线程 ID 补读活动 span；异步事件仅使用自己的快照。
     *
     * @param eventMdc      事件 MDC
     * @param eventThreadId 事件生产线程 ID，未知时不得传入当前消费线程 ID
     * @return 独立的事件 MDC 副本
     */
    public static Map<String, String> snapshotForEvent(Map<String, String> eventMdc, long eventThreadId) {
        Map<String, String> snapshot = new LinkedHashMap<>();
        if (eventMdc != null) {
            snapshot.putAll(eventMdc);
        }
        if (eventThreadId == Thread.currentThread().threadId() && !Boolean.TRUE.equals(CAPTURING.get())) {
            try {
                CAPTURING.set(Boolean.TRUE);
                TraceContextSnapshot context = readCurrent();
                snapshot.remove(MdcConstant.SKYWALKING_TRACE_ID);
                snapshot.remove(MdcConstant.SKYWALKING_SEGMENT_ID);
                snapshot.remove(MdcConstant.SKYWALKING_SPAN_ID);
                if (context != null) {
                    snapshot.put(MdcConstant.SKYWALKING_TRACE_ID, context.traceId());
                    snapshot.put(MdcConstant.SKYWALKING_SEGMENT_ID, context.segmentId());
                    snapshot.put(MdcConstant.SKYWALKING_SPAN_ID, context.spanId());
                }
            } finally {
                CAPTURING.remove();
            }
        }
        return snapshot.isEmpty() ? null : snapshot;
    }

    /**
     * 按当前 SPI 注册视图读取扩展，不缓存动态实例或未命中结果。
     *
     * @return 完整的活动上下文，无实现、无上下文或读取失败时为 null
     */
    private static TraceContextSnapshot readCurrent() {
        try {
            TraceContextProvider provider = ServiceProvider.of(TraceContextProvider.class)
                    .getExtension(PROVIDER_NAME);
            return provider == null ? null : provider.capture();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
