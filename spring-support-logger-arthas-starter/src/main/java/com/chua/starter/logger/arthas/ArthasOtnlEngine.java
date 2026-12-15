package com.chua.starter.logger.arthas;

import com.chua.common.support.apm.OtnlEngine;
import com.chua.common.support.apm.OtnlMetricQuery;
import com.chua.common.support.apm.OtnlQuery;
import com.chua.common.support.apm.OtnlTag;
import com.chua.common.support.apm.OtnlTraceState;
import com.chua.common.support.apm.model.OtnlAlarm;
import com.chua.common.support.apm.model.OtnlEndpoint;
import com.chua.common.support.apm.model.OtnlHealth;
import com.chua.common.support.apm.model.OtnlInstance;
import com.chua.common.support.apm.model.OtnlLogRecord;
import com.chua.common.support.apm.model.OtnlMetricSeries;
import com.chua.common.support.apm.model.OtnlService;
import com.chua.common.support.apm.model.OtnlSpan;
import com.chua.common.support.apm.model.OtnlStatus;
import com.chua.common.support.apm.model.OtnlTopology;
import com.chua.common.support.apm.model.OtnlTrace;
import com.chua.common.support.spi.annotations.Spi;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Arthas 的 {@link OtnlEngine} 读侧实现（SPI 名 {@code arthas}）。
 * <p>
 * 数据来源是 {@link LoggerArthasClient} 的本进程诊断环形缓冲（每次受限诊断一条链路），
 * 不查任何外部后端：端点固定 {@code local}、模式 {@code agent}。
 * 未装配/未 attach 时 {@link #status()} 报不可用，前端与 {@code /v2/logger/trace/spans}
 * 据此降级为空，不会把“没挂 Arthas”误报成“链路不存在”。
 * 拓扑/告警/剖析 Arthas 没有对应数据面，诚实返回空（与既有实现约定一致）。
 * </p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Spi("arthas")
public class ArthasOtnlEngine implements OtnlEngine {

    @Override
    public String name() {
        return "arthas";
    }

    @Override
    public List<String> capabilities() {
        return List.of(CAP_SERVICES, CAP_INSTANCES, CAP_ENDPOINTS, CAP_TRACES, CAP_LOGS);
    }

    @Override
    public OtnlStatus status() {
        LoggerArthasClient client = client();
        if (client == null) {
            return OtnlStatus.unavailable(name(),
                    "Arthas 桥未装配（未引入 spring-support-logger-arthas-starter 或 plugin.logger.arthas.enabled=false）；日志视图仍可使用");
        }
        if (!client.isAttached() && client.diagnostics().isEmpty()) {
            return OtnlStatus.unavailable(name(),
                    client.attachMessage() + "；请在启动参数配 -javaagent 或 arthas-boot 挂载后重试");
        }
        // 已 attach 或已有诊断样本（telnet 已通）都算可用：attach 的失败不掩盖已采集的链路数据
        return OtnlStatus.available(name(), "4.3.5", "local", "agent", capabilities());
    }

    @Override
    public List<OtnlService> services(OtnlQuery query) {
        LoggerArthasClient client = client();
        if (client == null) {
            return List.of();
        }
        List<LoggerArthasDiagnostic> diagnostics = inWindow(client.diagnostics(), query);
        if (diagnostics.isEmpty()) {
            return List.of();
        }
        long calls = diagnostics.stream().mapToLong(d -> d.spans().size()).sum();
        long errors = diagnostics.stream().flatMap(d -> d.spans().stream()).filter(LoggerArthasDiagnostic.Span::error).count();
        double avg = average(diagnostics);
        return List.of(new OtnlService(null, serviceName(), null, List.of("GENERAL"),
                1, (int) diagnostics.stream().map(ArthasOtnlEngine::endpoint).distinct().count(),
                calls, avg, percentile(diagnostics, 95), percentile(diagnostics, 99),
                calls == 0 ? 0D : (double) errors * 100D / calls,
                List.of(OtnlTag.of("source", "arthas"), OtnlTag.of("attach", String.valueOf(client.isAttached())))));
    }

    @Override
    public List<OtnlInstance> instances(String serviceName, OtnlQuery query) {
        LoggerArthasClient client = client();
        if (client == null) {
            return List.of();
        }
        String name = serviceName();
        List<OtnlTag> attributes = new ArrayList<>();
        attributes.add(OtnlTag.of("host", hostName()));
        attributes.add(OtnlTag.of("pid", String.valueOf(ProcessHandle.current().pid())));
        attributes.add(OtnlTag.of("agent", "arthas"));
        attributes.add(OtnlTag.of("telnetPort", String.valueOf(client.properties().getTelnetPort())));
        return List.of(new OtnlInstance(name, name, name, "JAVA", System.currentTimeMillis(), attributes));
    }

    @Override
    public List<OtnlEndpoint> endpoints(String serviceName, OtnlQuery query) {
        LoggerArthasClient client = client();
        if (client == null) {
            return List.of();
        }
        String keyword = query == null || query.keyword() == null ? "" : query.keyword().toLowerCase();
        Map<String, List<LoggerArthasDiagnostic.Span>> groups = new LinkedHashMap<>();
        for (LoggerArthasDiagnostic diagnostic : inWindow(client.diagnostics(), query)) {
            groups.computeIfAbsent(endpoint(diagnostic), key -> new ArrayList<>()).addAll(diagnostic.spans());
        }
        List<OtnlEndpoint> result = new ArrayList<>(groups.size());
        groups.forEach((endpointName, spans) -> {
            if (!keyword.isEmpty() && !endpointName.toLowerCase().contains(keyword)) {
                return;
            }
            long errors = spans.stream().filter(LoggerArthasDiagnostic.Span::error).count();
            double avg = spans.isEmpty() ? 0D
                    : spans.stream().mapToLong(LoggerArthasDiagnostic.Span::durationMs).average().orElse(0D);
            result.add(new OtnlEndpoint(null, serviceName(), endpointName, spans.size(),
                    avg, percentileSpans(spans, 95), percentileSpans(spans, 99),
                    spans.isEmpty() ? 0D : (double) errors * 100D / spans.size(),
                    List.of(OtnlTag.of("source", "arthas"))));
        });
        result.sort(Comparator.comparingLong(OtnlEndpoint::calls).reversed());
        return result;
    }

    @Override
    public List<OtnlTrace> traces(OtnlQuery query) {
        LoggerArthasClient client = client();
        if (client == null) {
            return List.of();
        }
        boolean onlyError = query != null && query.stateOrAll() == OtnlTraceState.ERROR;
        String endpointFilter = query == null ? null : query.endpointName();
        List<OtnlTrace> result = new ArrayList<>();
        for (LoggerArthasDiagnostic diagnostic : inWindow(client.diagnostics(), query)) {
            String endpoint = endpoint(diagnostic);
            if (endpointFilter != null && !endpointFilter.isBlank() && !endpointFilter.equals(endpoint)) {
                continue;
            }
            boolean error = diagnostic.spans().stream().anyMatch(LoggerArthasDiagnostic.Span::error);
            if (onlyError && !error) {
                continue;
            }
            long start = diagnostic.capturedAt();
            long end = diagnostic.spans().isEmpty() ? start
                    : diagnostic.spans().stream().mapToLong(LoggerArthasDiagnostic.Span::endTime).max().orElse(start);
            result.add(OtnlTrace.summary(diagnostic.traceId(), serviceName(), endpoint,
                    Math.max(0L, end - start), start, end, error, diagnostic.spans().size()));
        }
        Comparator<OtnlTrace> comparator = query != null && query.orderByDuration()
                ? Comparator.comparingLong(OtnlTrace::durationMs).reversed()
                : Comparator.comparingLong(OtnlTrace::startTime).reversed();
        result.sort(comparator);
        return page(result, query);
    }

    @Override
    public OtnlTrace trace(String traceId) {
        LoggerArthasClient client = client();
        if (client == null || traceId == null || traceId.isBlank()) {
            return null;
        }
        LoggerArthasDiagnostic diagnostic = client.diagnostic(traceId.trim());
        if (diagnostic == null) {
            return null;
        }
        String service = serviceName();
        List<OtnlSpan> spans = new ArrayList<>(diagnostic.spans().size());
        long start = diagnostic.capturedAt();
        long end = start;
        boolean error = false;
        // 按深度栈还原父子：depth 0 为根，其余挂到最近的浅一层节点
        List<String> stack = new ArrayList<>();
        for (int i = 0; i < diagnostic.spans().size(); i++) {
            LoggerArthasDiagnostic.Span span = diagnostic.spans().get(i);
            String spanId = String.valueOf(i);
            int depth = Math.max(0, span.depth());
            while (stack.size() > depth) {
                stack.remove(stack.size() - 1);
            }
            String parentSpanId = stack.isEmpty() ? null : stack.get(stack.size() - 1);
            stack.add(spanId);
            error = error || span.error();
            end = Math.max(end, span.endTime());
            List<OtnlTag> tags = new ArrayList<>();
            tags.add(OtnlTag.of("class", span.className() == null ? "" : span.className()));
            tags.add(OtnlTag.of("method", span.methodName() == null ? "" : span.methodName()));
            tags.add(OtnlTag.of("costMs", String.valueOf(span.durationMs())));
            tags.add(OtnlTag.of("source", "arthas"));
            List<OtnlSpan.OtnlSpanLog> logs = new ArrayList<>();
            if (span.error()) {
                logs.add(new OtnlSpan.OtnlSpanLog(span.endTime(),
                        List.of(OtnlTag.of("event", "error"),
                                OtnlTag.of("message", "Arthas 采样命中异常出口"))));
            }
            spans.add(new OtnlSpan(diagnostic.traceId(), null, spanId, parentSpanId,
                    service, service, span.className() + "#" + span.methodName(),
                    "Unknown", depth == 0 ? "Entry" : "Local", "arthas", null,
                    span.startTime(), span.endTime(), span.durationMs(), span.error(), tags, logs));
        }
        return new OtnlTrace(diagnostic.traceId(), service, endpoint(diagnostic),
                Math.max(0L, end - start), start, end, error, spans.size(), List.copyOf(spans));
    }

    @Override
    public OtnlTopology topology(OtnlQuery query) {
        // 本进程采样无法还原服务间拓扑
        return OtnlTopology.empty();
    }

    @Override
    public OtnlMetricSeries metrics(OtnlMetricQuery query) {
        return OtnlMetricSeries.empty(query == null ? null : query.name(),
                query == null ? com.chua.common.support.apm.OtnlScope.SERVICE : query.scopeOrService(),
                query == null ? null : query.serviceName());
    }

    @Override
    public List<OtnlAlarm> alarms(OtnlQuery query) {
        return List.of();
    }

    @Override
    public List<OtnlLogRecord> logs(OtnlQuery query) {
        LoggerArthasClient client = client();
        if (client == null) {
            return List.of();
        }
        String service = serviceName();
        List<OtnlLogRecord> result = new ArrayList<>();
        for (LoggerArthasDiagnostic diagnostic : inWindow(client.diagnostics(), query)) {
            result.add(new OtnlLogRecord(diagnostic.capturedAt(), service, service,
                    endpoint(diagnostic), diagnostic.traceId(),
                    diagnostic.success() ? "INFO" : "WARN", "text/plain",
                    "[Arthas] " + diagnostic.className() + "#" + diagnostic.methodName() + " " + diagnostic.message(),
                    List.of(OtnlTag.of("source", "arthas"),
                            OtnlTag.of("parentTraceId", diagnostic.parentTraceId() == null ? "" : diagnostic.parentTraceId()))));
            for (LoggerArthasDiagnostic.Span span : diagnostic.spans()) {
                if (query != null && query.traceId() != null && !query.traceId().isBlank()
                        && !query.traceId().equals(diagnostic.traceId())) {
                    continue;
                }
                result.add(new OtnlLogRecord(span.startTime(), service, service,
                        span.className() + "#" + span.methodName(), diagnostic.traceId(),
                        span.error() ? "ERROR" : "INFO", "text/plain",
                        "cost=" + span.durationMs() + "ms" + (span.error() ? " 异常出口" : ""),
                        List.of(OtnlTag.of("source", "arthas"))));
            }
        }
        result.sort(Comparator.comparingLong(OtnlLogRecord::timestamp).reversed());
        return result;
    }

    @Override
    public OtnlHealth health(OtnlQuery query) {
        LoggerArthasClient client = client();
        if (client == null) {
            return OtnlHealth.empty("Arthas 桥未装配");
        }
        List<LoggerArthasDiagnostic> diagnostics = inWindow(client.diagnostics(), query);
        if (diagnostics.isEmpty()) {
            return OtnlHealth.empty("Arthas 环形缓冲内暂无诊断（尚未执行受限诊断或已过保留期）");
        }
        long calls = diagnostics.stream().mapToLong(d -> d.spans().size()).sum();
        long errors = diagnostics.stream().flatMap(d -> d.spans().stream()).filter(LoggerArthasDiagnostic.Span::error).count();
        double errorRate = calls == 0 ? 0D : (double) errors * 100D / calls;
        String level = errorRate > 1D ? "DEGRADED" : "HEALTHY";
        return new OtnlHealth(level, 0D, errorRate, average(diagnostics), percentile(diagnostics, 99),
                1, (int) diagnostics.stream().map(ArthasOtnlEngine::endpoint).distinct().count(), 0,
                "数据来源：Arthas 本进程 telnet 受限诊断环形缓冲");
    }

    @Override
    public void close() {
        // 数据面由客户端持有（telnet 短连接），引擎不持有资源
    }

    private LoggerArthasClient client() {
        try {
            return LoggerArthasHolder.get();
        } catch (Throwable e) {
            log.debug("[arthas] 读取客户端失败: {}", e.getMessage());
            return null;
        }
    }

    private List<LoggerArthasDiagnostic> inWindow(List<LoggerArthasDiagnostic> diagnostics, OtnlQuery query) {
        if (diagnostics == null || diagnostics.isEmpty()) {
            return List.of();
        }
        long end = query == null || query.endTime() <= 0 ? System.currentTimeMillis() : query.endTime();
        long start = query == null || query.startTime() <= 0 ? end - 30 * 60_000L : query.startTime();
        String traceFilter = query == null ? null : query.traceId();
        List<LoggerArthasDiagnostic> result = new ArrayList<>();
        for (LoggerArthasDiagnostic diagnostic : diagnostics) {
            if (diagnostic.capturedAt() < start || diagnostic.capturedAt() > end) {
                continue;
            }
            if (traceFilter != null && !traceFilter.isBlank() && !traceFilter.equals(diagnostic.traceId())) {
                continue;
            }
            result.add(diagnostic);
        }
        return result;
    }

    private static String endpoint(LoggerArthasDiagnostic diagnostic) {
        return diagnostic.className() + "#" + diagnostic.methodName();
    }

    private static String serviceName() {
        String fromProperty = System.getProperty("spring.application.name");
        if (fromProperty != null && !fromProperty.isBlank()) {
            return fromProperty;
        }
        String fromEnv = System.getenv("SPRING_APPLICATION_NAME");
        return fromEnv == null || fromEnv.isBlank() ? "local-java-service" : fromEnv;
    }

    private static String hostName() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "localhost";
        }
    }

    private static double average(List<LoggerArthasDiagnostic> diagnostics) {
        long total = 0;
        long count = 0;
        for (LoggerArthasDiagnostic diagnostic : diagnostics) {
            for (LoggerArthasDiagnostic.Span span : diagnostic.spans()) {
                total += span.durationMs();
                count++;
            }
        }
        return count == 0 ? 0D : (double) total / count;
    }

    private static double percentile(List<LoggerArthasDiagnostic> diagnostics, double percent) {
        List<LoggerArthasDiagnostic.Span> all = new ArrayList<>();
        for (LoggerArthasDiagnostic diagnostic : diagnostics) {
            all.addAll(diagnostic.spans());
        }
        return percentileSpans(all, percent);
    }

    private static double percentileSpans(List<LoggerArthasDiagnostic.Span> spans, double percent) {
        if (spans.isEmpty()) {
            return 0D;
        }
        List<Long> durations = new ArrayList<>(spans.size());
        for (LoggerArthasDiagnostic.Span span : spans) {
            durations.add(span.durationMs());
        }
        durations.sort(Long::compareTo);
        int index = (int) Math.ceil(percent / 100D * durations.size()) - 1;
        return durations.get(Math.max(0, Math.min(index, durations.size() - 1)));
    }

    private static <T> List<T> page(List<T> list, OtnlQuery query) {
        if (query == null) {
            return list;
        }
        int pageNum = Math.max(1, query.pageNum());
        int pageSize = query.pageSize() <= 0 ? 20 : Math.min(query.pageSize(), 500);
        int from = Math.min(list.size(), (pageNum - 1) * pageSize);
        int to = Math.min(list.size(), from + pageSize);
        return list.subList(from, to);
    }
}
