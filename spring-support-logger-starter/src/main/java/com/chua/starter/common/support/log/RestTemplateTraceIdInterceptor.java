package com.chua.starter.common.support.log;

import com.chua.starter.logger.constant.MdcConstant;
import org.slf4j.MDC;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.lang.NonNull;

import java.io.IOException;
import com.chua.common.support.utils.StringUtils;

import static com.chua.starter.logger.constant.MdcConstant.PARENT_TRACE_ID;
import static com.chua.starter.logger.constant.MdcConstant.X_PARENT_TRACE_ID;
import static com.chua.starter.logger.constant.MdcConstant.X_TRACE_ID;

/**
 * RestTemplate 追踪标识拦截器
 * <p>
 * 在RestTemplate请求中添加追踪标识头：当前 {@code traceId} 写为
 * {@code x-trace-id}，父链路 {@code parentTraceId} 写为
 * {@code x-parent-trace-id}；没有父链路时只发当前值。
 * </p>
 *
 * @since 2024/01/01
 * @author CH
 */
public class RestTemplateTraceIdInterceptor implements ClientHttpRequestInterceptor {


    @Override
    @NonNull
    /**
     * Intercept
     * @param request 请求
     * @param body 主体
     * @param execution execution
     */
    public ClientHttpResponse intercept(@NonNull HttpRequest request, @NonNull byte[] body,
                                         @NonNull ClientHttpRequestExecution execution) throws IOException {
        String traceId = MDC.get(MdcConstant.TRACE_ID);
        if (StringUtils.isNotEmpty(traceId)) {
            request.getHeaders().add(X_TRACE_ID, traceId);
        }
        String parentTraceId = MDC.get(PARENT_TRACE_ID);
        if (StringUtils.isNotEmpty(parentTraceId)) {
            request.getHeaders().add(X_PARENT_TRACE_ID, parentTraceId);
        }
        return execution.execute(request, body);
    }
}
