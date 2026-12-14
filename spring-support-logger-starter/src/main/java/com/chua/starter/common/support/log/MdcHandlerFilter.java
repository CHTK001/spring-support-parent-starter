package com.chua.starter.common.support.log;

import com.chua.starter.logger.constant.MdcConstant;
import com.chua.starter.logger.context.TraceContexts;
import com.chua.spring.support.utils.RequestUtils;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.io.IOException;
import java.util.UUID;
import com.chua.common.support.utils.StringUtils;

/**
 * MDC处理过滤器
 * <p>
 * 在请求进入时设置追踪标识，请求结束时清理MDC上下文。
 * </p>
 *
 * @since 2024/01/01
 * @author CH
 */
public class MdcHandlerFilter implements Filter {

    @Override
    /**
     * 执行过滤
    */
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        try {
            HttpServletRequest httpRequest = (HttpServletRequest) request;
            
 // 设置追踪标识
            String traceId = httpRequest.getHeader(MdcConstant.X_TRACE_ID);
            String parentTraceId = httpRequest.getHeader(MdcConstant.X_PARENT_TRACE_ID);
            if (StringUtils.isEmpty(traceId)) {
                traceId = UUID.randomUUID().toString().replace("-", "");
            }
            MDC.put(MdcConstant.TRACE_ID, traceId);
            if (StringUtils.isNotEmpty(parentTraceId)) {
                MDC.put(MdcConstant.PARENT_TRACE_ID, parentTraceId);
            }
            TraceContexts.captureIfAvailable();

            // 回写响应头：客户端可据此 traceId 在链路汇聚日志里检索整条链路
            if (response instanceof HttpServletResponse httpResponse) {
                httpResponse.setHeader(MdcConstant.X_TRACE_ID, traceId);
            }
            
 // 设置用户标识，如果没有则设置为N/A
            String userId = RequestUtils.getUserId();
            MDC.put(MdcConstant.USER_ID, (StringUtils.isNotEmpty(userId)) ? userId : "N/A");
            
            // 设置请求IP，如果没有则设置为N/A
            String requestIp = RequestUtils.getIpAddress(httpRequest);
            MDC.put(MdcConstant.REQUEST_IP, (StringUtils.isNotEmpty(requestIp)) ? requestIp : "N/A");
            
            chain.doFilter(request, response);
        } finally {
            // 请求边界是链路收口的最准信号：先 flush 该 traceId 的汇聚块，再清线程变量
            try {
                TraceLogPortal.flushCurrent(MDC.get(MdcConstant.TRACE_ID));
            } catch (Throwable ignore) {
                // 汇聚未启用或异常都不影响宿主
            }
            MDC.clear();
        }
    }
}
