package com.chua.starter.logger.context;

import com.chua.common.support.trace.TraceContext;
import com.chua.common.support.trace.TraceContextSnapshot;
import com.chua.common.support.trace.TraceFlow;
import com.chua.common.support.trace.TraceSource;
import com.chua.starter.logger.constant.MdcConstant;
import org.slf4j.MDC;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Logger 的可选链路上下文入口：把当前线程活动的 APM 上下文写进 MDC。
 *
 * <p>只消费 common 的 {@code TraceContextProvider} SPI，按名读取已安装的实现，因此
 * logger 不需要依赖 SkyWalking 或 OpenTelemetry 的任何制品；没装实现时保持零行为。
 * 每个实现在 MDC 里使用自己的键，互不覆盖：</p>
 * <ul>
 *   <li>{@code skywalking} → {@code skywalkingTraceId} / {@code skywalkingSegmentId} / {@code skywalkingSpanId}</li>
 *   <li>{@code opentelemetry} → {@code otelTraceId} / {@code otelSpanId}</li>
 * </ul>
 *
 * <p>只在生产线程读取活动上下文；异步消费者仅复制事件已有的 MDC。SPI 读取失败一律隔离，
 * 读取过程中的内部日志不得递归采集上下文。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public final class TraceContexts {

    private static final ThreadLocal<Boolean> CAPTURING = new ThreadLocal<>();

    /**
     * 支持的后端：SPI 名与 MDC 键一一对应，null 键表示该后端没有这个概念。
     */
    private static final List<Binding> BINDINGS = List.of(
            new Binding("skywalking", MdcConstant.SKYWALKING_TRACE_ID,
                    MdcConstant.SKYWALKING_SEGMENT_ID, MdcConstant.SKYWALKING_SPAN_ID),
            new Binding("opentelemetry", MdcConstant.OTEL_TRACE_ID, null, MdcConstant.OTEL_SPAN_ID));

    private TraceContexts() {
    }

    /**
     * 请求入口或日志生产点刷新 MDC；无活动上下文时清除可能继承的旧标识。
     */
    public static void captureIfAvailable() {
        if (Boolean.TRUE.equals(CAPTURING.get())) {
            return;
        }
        try {
            CAPTURING.set(Boolean.TRUE);
            for (Binding binding : BINDINGS) {
                binding.clear();
            }
            for (Binding binding : BINDINGS) {
                binding.write(read(binding.provider()));
            }
        } catch (Throwable ignored) {
            // 可选能力不可用时不得影响业务请求或日志。
        } finally {
            CAPTURING.remove();
        }
    }

    /**
     * 复制事件上下文，不读取当前线程的活动状态。
     *
     * @param eventMdc 日志框架在生产线程保存的 MDC
     * @return 独立副本，无上下文时为 null
     */
    public static Map<String, String> snapshotForEvent(Map<String, String> eventMdc) {
        return eventMdc == null || eventMdc.isEmpty() ? null : new LinkedHashMap<>(eventMdc);
    }

    /**
     * 同步事件按线程 ID 补读活动上下文；异步事件仅使用自己的快照。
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
                for (Binding binding : BINDINGS) {
                    binding.clear(snapshot);
                    binding.write(snapshot, read(binding.provider()));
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
     * @param providerName SPI 名
     * @return 活动上下文，无实现、无上下文或读取失败时为 null
     */
    private static TraceContextSnapshot read(String providerName) {
        try {
            TraceSource source = TraceFlow.fromSource(providerName);
            if (source == null || !source.available()) {
                return null;
            }
            TraceContext context = source.current();
            return context == null ? null
                    : new TraceContextSnapshot(context.traceId(), context.segmentId(), context.spanId());
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * 一条后端标识到 MDC 键的映射。
     *
     * @param provider   SPI 名
     * @param traceKey   traceId 的 MDC 键
     * @param segmentKey segmentId 的 MDC 键，null 表示该后端无 segment
     * @param spanKey    spanId 的 MDC 键
     */
    private record Binding(String provider, String traceKey, String segmentKey, String spanKey) {

        void clear() {
            MDC.remove(traceKey);
            if (segmentKey != null) {
                MDC.remove(segmentKey);
            }
            MDC.remove(spanKey);
        }

        void clear(Map<String, String> target) {
            target.remove(traceKey);
            if (segmentKey != null) {
                target.remove(segmentKey);
            }
            target.remove(spanKey);
        }

        void write(TraceContextSnapshot context) {
            if (context == null) {
                return;
            }
            MDC.put(traceKey, context.traceId());
            if (segmentKey != null && context.segmentId() != null) {
                MDC.put(segmentKey, context.segmentId());
            }
            MDC.put(spanKey, context.spanId());
        }

        void write(Map<String, String> target, TraceContextSnapshot context) {
            if (context == null) {
                return;
            }
            target.put(traceKey, context.traceId());
            if (segmentKey != null && context.segmentId() != null) {
                target.put(segmentKey, context.segmentId());
            }
            target.put(spanKey, context.spanId());
        }
    }
}
