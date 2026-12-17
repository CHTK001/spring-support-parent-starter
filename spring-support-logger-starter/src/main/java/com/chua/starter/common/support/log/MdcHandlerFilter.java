package com.chua.starter.common.support.log;

import com.chua.starter.logger.constant.MdcConstant;
import com.chua.starter.logger.context.TraceContexts;
import com.chua.spring.support.utils.RequestUtils;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;

import java.io.IOException;
import com.chua.common.support.trace.TraceContext;
import com.chua.common.support.trace.TraceFlow;
import com.chua.common.support.utils.StringUtils;

/**
 * MDC处理过滤器
 * <p>
 * 请求边界开启/接续一条链路：上游带 {@code x-trace-id} 时沿用该标识，否则由追踪门户生成全局唯一的
 * {@code traceId}；{@link TraceFlow#attach(TraceContext)} 会把 {@code traceId}/{@code spanId} 写入 MDC
 * （{@code mdc} 数据来源），并同步到其它可写来源。请求结束先 flush 该链路的汇聚块，再解绑并清理 MDC。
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
        String traceId = null;
        try {
            HttpServletRequest httpRequest = (HttpServletRequest) request;
            String parentTraceId = httpRequest.getHeader(MdcConstant.X_PARENT_TRACE_ID);
            String incomingTraceId = httpRequest.getHeader(MdcConstant.X_TRACE_ID);
            // 链路标识的唯一来源是追踪门户：接入上游链路或新建一条，不再自己造 UUID
            TraceContext context = StringUtils.isEmpty(incomingTraceId)
                    ? TraceFlow.start() : TraceFlow.start(incomingTraceId);
            TraceFlow.attach(context);
            traceId = context.traceId();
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
            // 请求边界是链路收口的最准信号：先 flush 该 traceId 的汇聚块，再解绑与清线程变量
            try {
                TraceLogPortal.flushCurrent(traceId);
            } catch (Throwable ignore) {
                // 汇聚未启用或异常都不影响宿主
            }
            try {
                TraceFlow.detach();
            } catch (Throwable ignore) {
                // 追踪未装配时也不影响请求收尾
            }
            MDC.clear();
        }
    }
}
