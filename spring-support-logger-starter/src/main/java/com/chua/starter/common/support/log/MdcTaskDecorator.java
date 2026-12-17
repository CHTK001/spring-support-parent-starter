package com.chua.starter.common.support.log;

import com.chua.common.support.trace.TraceFlow;
import com.chua.starter.logger.constant.MdcConstant;
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;
import org.springframework.lang.NonNull;

import java.util.Map;

/**
 * MDC 任务装饰器
 * <p>
 * 在 Spring 线程池提交任务时捕获当前 MDC。任务开始时把提交方的
 * {@code traceId} 记为 {@code parentTraceId}，当前 {@code traceId} 换成新生成的
 * 链路标识；任务结束清理，避免池内复用线程串话。
 * </p>
 * <p>
 * 若提交方本身还没有 traceId（例如定时任务首跳），任务内保持新建标识，
 * {@code parentTraceId} 不写入，避免空父链路干扰检索。
 * </p>
 *
 * @since 2024/01/01
 * @author CH
 */
public class MdcTaskDecorator implements TaskDecorator {

    @Override
    @NonNull
    /**
     * Decorate
     *
     * @param runnable runnable
     * @return decorate的结果
     */
    public Runnable decorate(@NonNull Runnable runnable) {
        Map<String, String> contextMap = MDC.getCopyOfContextMap();
        return () -> {
            try {
                if (contextMap != null) {
                    MDC.setContextMap(contextMap);
                    String parentTraceId = contextMap.get(MdcConstant.TRACE_ID);
                    if (parentTraceId != null && !parentTraceId.isBlank()) {
                        MDC.put(MdcConstant.PARENT_TRACE_ID, parentTraceId);
                        MDC.put(MdcConstant.TRACE_ID, TraceFlow.generator(null).newTraceId());
                    }
                }
                runnable.run();
            } finally {
                MDC.clear();
            }
        };
    }
}
