package com.chua.starter.logger.opentelemetry;

import com.chua.opentelemetry.support.client.OpenTelemetryClient;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;

/**
 * 为每个 HTTP 请求生成 server Span，让请求内的日志自动带上 traceId/spanId。
 *
 * <p>日志侧无需改动：logback 的 TurboFilter 会在事件生成前读取活动上下文并写入 MDC，
 * 桥接 Appender 再从 MDC 取 {@code otelTraceId} / {@code otelSpanId}。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class LoggerHttpSpanFilter extends OncePerRequestFilter {

    private final OpenTelemetryClient client;
    private final List<String> ignorePaths;

    /**
     * @param client      OpenTelemetry 客户端
     * @param ignorePaths 不埋点的路径前缀
     */
    public LoggerHttpSpanFilter(OpenTelemetryClient client, List<String> ignorePaths) {
        this.client = client;
        this.ignorePaths = ignorePaths == null ? List.of() : List.copyOf(ignorePaths);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (ignored(path)) {
            chain.doFilter(request, response);
            return;
        }
        String method = request.getMethod();
        // 先从 traceparent 提取远端父上下文，再建 server span 并挂当前作用域，
        // 否则上游链路与本请求链路会断裂（日志里两个不同 traceId）。
        Context parent = extractParent(request);
        Span span = client.startScopedSpan(method + " " + path, SpanKind.SERVER, parent);
        span.setAttribute("http.request.method", method);
        span.setAttribute("url.path", path);
        SpanContext parentContext = parentSpanContext(parent);
        if (parentContext != null) {
            span.setAttribute("http.request.parent_trace_id", parentContext.getTraceId());
        }
        try (Scope ignoredScope = span.makeCurrent()) {
            chain.doFilter(request, response);
            if (response.getStatus() >= 500) {
                span.setStatus(StatusCode.ERROR);
            }
        } catch (ServletException | IOException | RuntimeException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR, e.getMessage());
            throw e;
        } finally {
            span.setAttribute("http.response.status_code", response.getStatus());
            span.end();
        }
    }

    /**
     * 从请求头提取 W3C traceparent 父上下文。无头/非法头时回落当前线程上下文。
     *
     * @param request HTTP 请求
     * @return 父上下文，永不为 null
     */
    static Context extractParent(HttpServletRequest request) {
        try {
            return W3CTraceContextPropagator.getInstance().extract(Context.root(), request, new TextMapGetter<HttpServletRequest>() {
                @Override
                public Iterable<String> keys(HttpServletRequest carrier) {
                    return java.util.Collections.list(carrier.getHeaderNames());
                }

                @Override
                public String get(HttpServletRequest carrier, String key) {
                    return carrier.getHeader(key);
                }
            });
        } catch (Throwable ignored) {
            return Context.current();
        }
    }

    /**
     * 取父上下文里的 SpanContext（无则 null）。
     *
     * @param parent 父上下文
     * @return 远端 SpanContext，无则 null
     */
    private static SpanContext parentSpanContext(Context parent) {
        if (parent == null) {
            return null;
        }
        Span parentSpan = Span.fromContext(parent);
        SpanContext ctx = parentSpan == null ? null : parentSpan.getSpanContext();
        return ctx != null && ctx.isValid() ? ctx : null;
    }

    private boolean ignored(String path) {
        for (String prefix : ignorePaths) {
            if (prefix != null && !prefix.isBlank() && path.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
