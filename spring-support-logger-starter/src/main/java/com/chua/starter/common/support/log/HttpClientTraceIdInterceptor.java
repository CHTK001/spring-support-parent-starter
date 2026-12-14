package com.chua.starter.common.support.log;

import com.chua.starter.logger.constant.MdcConstant;
import org.apache.hc.core5.http.HttpRequest;
import org.apache.hc.core5.http.HttpRequestInterceptor;
import org.apache.hc.core5.http.protocol.HttpContext;
import org.slf4j.MDC;
import com.chua.common.support.utils.StringUtils;

import static com.chua.starter.logger.constant.MdcConstant.PARENT_TRACE_ID;
import static com.chua.starter.logger.constant.MdcConstant.TRACE_ID;
import static com.chua.starter.logger.constant.MdcConstant.X_PARENT_TRACE_ID;
import static com.chua.starter.logger.constant.MdcConstant.X_TRACE_ID;

/**
 * http客户端 追踪标识拦截器（兼容 http客户端 5.x）。
 * <p>
 * 发起请求时把当前 {@code traceId} 写为 {@code x-trace-id}，父链路
 * {@code parentTraceId} 写为 {@code x-parent-trace-id}；没有父链路时只发当前值，
 * 避免下游把空父标识当成真实链路。
 * </p>
 * @author CH
 * @since 4.0.0
 */
public class HttpClientTraceIdInterceptor implements HttpRequestInterceptor {

    @Override
    /**
     * 处理
     * @param context 参数
     * @param entity 参数
     * @param request 参数
     * @return 返回值
     */
    public void process(HttpRequest request, org.apache.hc.core5.http.EntityDetails entity, HttpContext context) {
        String traceId = MDC.get(TRACE_ID);
        if (StringUtils.isNotEmpty(traceId)) {
            request.setHeader(X_TRACE_ID, traceId);
        }
        String parentTraceId = MDC.get(PARENT_TRACE_ID);
        if (StringUtils.isNotEmpty(parentTraceId)) {
            request.setHeader(X_PARENT_TRACE_ID, parentTraceId);
        }
    }
}
