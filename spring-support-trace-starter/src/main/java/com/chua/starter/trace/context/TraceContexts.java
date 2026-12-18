package com.chua.starter.trace.context;

import com.chua.common.support.trace.TraceContext;
import com.chua.common.support.trace.TraceContextSnapshot;
import com.chua.common.support.trace.TraceFlow;
import com.chua.common.support.trace.TraceSource;
import org.slf4j.MDC;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 链路上下文 → MDC 的唯一装配点（归 spring-support-trace-starter）。
 *
 * <p>按名从 utils 追踪门户取数据来源（{@code skywalking} / {@code opentelemetry} …），
 * 写入各自的 MDC 键，互不覆盖；读取失败一律隔离，不影响业务请求与日志。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public final class TraceContexts {

    private static final ThreadLocal<Boolean> CAPTURING = new ThreadLocal<>();

    private static final String SKY_TRACE = "skywalkingTraceId";
    private static final String SKY_SEGMENT = "skywalkingSegmentId";
    private static final String SKY_SPAN = "skywalkingSpanId";
    private static final String OTEL_TRACE = "otelTraceId";
    private static final String OTEL_SPAN = "otelSpanId";

    private static final List<Binding> BINDINGS = List.of(
            new Binding("skywalking", SKY_TRACE, SKY_SEGMENT, SKY_SPAN),
            new Binding("opentelemetry", OTEL_TRACE, null, OTEL_SPAN));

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
            // 可选能力不可用时不得影响业务请求或日志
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
     * @param eventThreadId 事件生产线程 ID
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
     * 按名从门户读取来源，不缓存实例或未命中结果。
     *
     * @param providerName 来源名
     * @return 只读快照，无实现/无上下文/失败时为 null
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
     * @param provider   来源名
     * @param traceKey   traceId 键
     * @param segmentKey segmentId 键，null 表示该来源无段概念
     * @param spanKey    spanId 键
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
