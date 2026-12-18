package com.chua.starter.trace.filter;

import com.chua.common.support.trace.TraceContext;
import com.chua.common.support.trace.TraceFlow;
import com.chua.spring.support.utils.RequestUtils;
import com.chua.starter.trace.context.TraceContexts;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.io.IOException;
import java.util.function.Consumer;

/**
 * 请求边界开立链路的唯一过滤器（归 spring-support-trace-starter）。
 *
 * <p>上游带 {@code x-trace-id} 时接续该标识，否则由追踪门户生成全局唯一 traceId；
 * {@link TraceFlow#attach(TraceContext)} 会把 traceId/spanId 写入 MDC（mdc 数据来源）。
 * 请求收尾时先执行外部登记的「链路收口」钩子（日志模块据此 flush 汇聚块），再解绑与清 MDC。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class MdcHandlerFilter implements Filter {

    public static final String X_TRACE_ID = "x-trace-id";
    public static final String X_PARENT_TRACE_ID = "x-parent-trace-id";
    public static final String TRACE_ID = "traceId";
    public static final String PARENT_TRACE_ID = "parentTraceId";
    public static final String USER_ID = "userId";
    public static final String REQUEST_IP = "requestIp";

    /**
     * 链路收口钩子（日志模块注册，负责 flush 该 traceId 的汇聚块）；未注册时为空操作。
     */
    private static volatile Consumer<String> flusher;

    /**
     * 注册链路收口钩子（幂等覆盖）。
     *
     * @param hook 收口动作，参数为 traceId
     */
    public static void setFlusher(Consumer<String> hook) {
        flusher = hook;
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        String traceId = null;
        try {
            HttpServletRequest httpRequest = (HttpServletRequest) request;
            String parentTraceId = httpRequest.getHeader(X_PARENT_TRACE_ID);
            String incomingTraceId = httpRequest.getHeader(X_TRACE_ID);
            TraceContext context = incomingTraceId == null || incomingTraceId.isBlank()
                    ? TraceFlow.start() : TraceFlow.start(incomingTraceId);
            TraceFlow.attach(context);
            traceId = context.traceId();
            if (parentTraceId != null && !parentTraceId.isBlank()) {
                MDC.put(PARENT_TRACE_ID, parentTraceId);
            }
            TraceContexts.captureIfAvailable();

            if (response instanceof HttpServletResponse httpResponse) {
                httpResponse.setHeader(X_TRACE_ID, traceId);
            }

            String userId = RequestUtils.getUserId();
            MDC.put(USER_ID, userId == null || userId.isBlank() ? "N/A" : userId);
            String requestIp = RequestUtils.getIpAddress(httpRequest);
            MDC.put(REQUEST_IP, requestIp == null || requestIp.isBlank() ? "N/A" : requestIp);

            chain.doFilter(request, response);
        } finally {
            Consumer<String> hook = flusher;
            if (hook != null) {
                try {
                    hook.accept(traceId);
                } catch (Throwable ignored) {
                    // 收口失败不得影响请求
                }
            }
            try {
                TraceFlow.detach();
            } catch (Throwable ignored) {
                // 追踪未装配时不影响收尾
            }
            MDC.clear();
        }
    }
}
