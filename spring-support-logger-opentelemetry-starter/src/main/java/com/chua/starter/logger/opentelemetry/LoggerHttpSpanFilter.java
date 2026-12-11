package com.chua.starter.logger.opentelemetry;

import com.chua.opentelemetry.support.client.OpenTelemetryClient;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.context.Scope;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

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
        Span span = client.startSpan(method + " " + path, SpanKind.SERVER);
        span.setAttribute("http.request.method", method);
        span.setAttribute("url.path", path);
        try (Scope ignoredScope = span.makeCurrent()) {
            chain.doFilter(request, response);
            if (response.getStatus() >= 500) {
                span.setStatus(StatusCode.ERROR);
            }
        } catch (ServletException | IOException | RuntimeException e) {
            span.recordException(e);
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.setAttribute("http.response.status_code", response.getStatus());
            span.end();
        }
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
