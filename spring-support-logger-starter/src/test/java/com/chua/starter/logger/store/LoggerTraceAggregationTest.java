package com.chua.starter.logger.store;

import com.chua.starter.logger.event.LoggerEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 日志与 OpenTelemetry 链路聚合测试（门户：{@link LoggerEventStore}）。
 * <p>
 * 断言「只有 otelTraceId 的事件也能聚合成一条链路，并按 APM traceId 反查到日志行」，
 * 这是 logger 与 OTel 链路打通的核心行为。
 * </p>
 *
 * @author CH
 * @since 4.0.0.51
 */
class LoggerTraceAggregationTest {

    /**
     * OTel traceId（32 位小写 hex）
     */
    private static final String OTEL_TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";

    /**
     * OTel spanId（16 位小写 hex）
     */
    private static final String OTEL_SPAN = "00f067aa0ba902b7";

    @Test
    void aggregatesByOtelTraceIdWhenRequestTraceIdIsAbsent() {
        MemoryLoggerEventStore store = new MemoryLoggerEventStore(1000);
        store.append(List.of(
                event("INFO", "first", null),
                event("ERROR", "second", null)));

        List<Map<String, Object>> traces = store.traces(null, 10);

        assertEquals(1, traces.size(), "同一 otelTraceId 的日志必须聚合成一条链路");
        Map<String, Object> row = traces.get(0);
        assertEquals(OTEL_TRACE, row.get("traceId"), "链路标识必须取 APM 侧 traceId");
        assertEquals("opentelemetry", row.get("traceProvider"), "必须标明链路来源");
        assertEquals(2L, row.get("count"));
        assertEquals(1L, row.get("errorCount"));
    }

    @Test
    void queryMatchesOtelTraceId() {
        MemoryLoggerEventStore store = new MemoryLoggerEventStore(1000);
        store.append(List.of(event("INFO", "hit", null), otherTraceEvent()));

        LoggerPage page = store.query(null, null, null, null, OTEL_TRACE, null, null, null, 10);

        assertEquals(1, page.getItems().size(), "按 APM traceId 查询必须只命中该链路的事件");
        assertEquals("hit", page.getItems().get(0).getMessage());
        assertEquals("", page.getCursor(), "仅一条命中时不应报告还有下一页");
        assertTrue(page.getItems().stream().allMatch(e -> OTEL_TRACE.equals(e.getOtelTraceId())));
    }

    @Test
    void streamMatchHitsOnlySameOtelTrace() {
        MemoryLoggerEventStore store = new MemoryLoggerEventStore(1000);
        store.append(List.of(event("INFO", "same", null), otherTraceEvent()));

        LoggerPage page = store.query(null, null, null, null, OTEL_TRACE, null, null, null, 10);

        assertEquals(1, page.getItems().size(), "同 otelTraceId 必须只命中同链路");
        assertEquals("same", page.getItems().get(0).getMessage());
        assertTrue(page.getItems().stream().allMatch(e -> OTEL_TRACE.equals(e.getOtelTraceId())));
    }

    @Test
    void queryFiltersByExactLoggerAndTracePresence() {
        MemoryLoggerEventStore store = new MemoryLoggerEventStore(1000);
        store.append(List.of(
                event("INFO", "hit", null),
                new LoggerEvent()
                        .setTs(System.currentTimeMillis())
                        .setApp("demo")
                        .setInstance("1@host")
                        .setLevel("INFO")
                        .setLogger("demo.OtherLogger")
                        .setMessage("other-logger")
                        .setOtelTraceId(OTEL_TRACE),
                new LoggerEvent()
                        .setTs(System.currentTimeMillis())
                        .setApp("demo")
                        .setInstance("1@host")
                        .setLevel("INFO")
                        .setLogger("demo.Logger")
                        .setMessage("no-trace")));

        LoggerPage exact = store.query(null, null, null, null, null, "demo.Logger", null, null, null, null, 10);
        assertEquals(2, exact.getItems().size(), "精确 Logger 只应命中同名日志");
        assertTrue(exact.getItems().stream().allMatch(e -> "demo.Logger".equals(e.getLogger())));

        LoggerPage traced = store.query(null, null, null, null, null, null, true, null, null, null, 10);
        assertEquals(2, traced.getItems().size(), "hasTrace 只应保留带有效链路标识的事件");

        List<Map<String, Object>> otelTraces = store.traces(null, 10, "opentelemetry", false, null, null);
        assertEquals(1, otelTraces.size(), "provider 过滤只应保留 OTel 链路");
        assertEquals("opentelemetry", otelTraces.get(0).get("traceProvider"));

        Map<String, Object> coverage = store.statsWithTraceCoverage(null, null).get("traceCoverage") instanceof Map<?, ?> map
                ? (Map<String, Object>) map : Map.of();
        assertEquals(3L, coverage.get("total"), "覆盖率总数必须与统计口径一致");
        assertEquals(2L, coverage.get("traced"), "覆盖率分子必须只算带链路事件");
        assertEquals(2L, coverage.get("opentelemetry"), "OTel 事件必须计入 OTel 来源");
    }

    @Test
    void keepsLoggerRequestTraceIdWhenOtelAbsent() {
        MemoryLoggerEventStore store = new MemoryLoggerEventStore(1000);
        LoggerEvent event = new LoggerEvent()
                .setTs(System.currentTimeMillis())
                .setApp("demo")
                .setInstance("1@host")
                .setLevel("INFO")
                .setLogger("demo.Logger")
                .setMessage("plain")
                .setTraceId("logger-request-1");
        store.append(List.of(event));

        List<Map<String, Object>> traces = store.traces(null, 10);

        assertEquals(1, traces.size());
        assertEquals("logger-request-1", traces.get(0).get("traceId"), "无 OTel 时仍按请求 traceId 聚合");
        assertEquals("logger", traces.get(0).get("traceProvider"));
    }

    private static LoggerEvent event(String level, String message, String requestTraceId) {
        return new LoggerEvent()
                .setTs(System.currentTimeMillis())
                .setApp("demo")
                .setInstance("1@host")
                .setLevel(level)
                .setLogger("demo.Logger")
                .setMessage(message)
                .setTraceId(requestTraceId)
                .setOtelTraceId(OTEL_TRACE)
                .setOtelSpanId(OTEL_SPAN);
    }

    private static LoggerEvent otherTraceEvent() {
        return new LoggerEvent()
                .setTs(System.currentTimeMillis())
                .setApp("demo")
                .setInstance("1@host")
                .setLevel("INFO")
                .setLogger("demo.Logger")
                .setMessage("other")
                .setTraceId("logger-request-2")
                .setOtelTraceId("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
    }
}
