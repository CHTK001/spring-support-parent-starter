package com.chua.starter.logger.appender;

import com.chua.starter.logger.constant.MdcConstant;
import com.chua.starter.logger.context.TraceContexts;
import com.chua.starter.logger.event.LoggerEvent;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Log4j2 桥接 Appender：把 {@link LogEvent} 转成 {@link LoggerEvent} 交给采集器。
 *
 * @author CH
 * @since 4.0.0.51
 */
public class Log4j2BridgeAppender extends AbstractAppender {

    private final Consumer<LoggerEvent> sink;

    /**
     * @param name Appender 名
     * @param sink 事件出口
     */
    public Log4j2BridgeAppender(String name, Consumer<LoggerEvent> sink) {
        super(name, null, null, true, Property.EMPTY_ARRAY);
        this.sink = sink;
    }

    @Override
    public void append(LogEvent event) {
        try {
            Map<String, String> eventContext = event.getContextData() == null
                    ? null : event.getContextData().toMap();
            Map<String, String> contextData = TraceContexts.snapshotForEvent(eventContext, event.getThreadId());
            LoggerEvent target = new LoggerEvent()
                    .setTs(event.getTimeMillis())
                    .setLevel(event.getLevel() == null ? "INFO" : event.getLevel().name())
                    .setThread(event.getThreadName())
                    .setLogger(event.getLoggerName())
                    .setMessage(event.getMessage() == null ? "" : event.getMessage().getFormattedMessage())
                    .setMdc(contextData)
                    .setTraceId(contextData == null ? null : contextData.get(MdcConstant.TRACE_ID))
                    .setSkywalkingTraceId(contextData == null ? null : contextData.get(MdcConstant.SKYWALKING_TRACE_ID))
                    .setSkywalkingSegmentId(contextData == null ? null : contextData.get(MdcConstant.SKYWALKING_SEGMENT_ID))
                    .setSkywalkingSpanId(contextData == null ? null : contextData.get(MdcConstant.SKYWALKING_SPAN_ID))
                    .setOtelTraceId(contextData == null ? null : contextData.get(MdcConstant.OTEL_TRACE_ID))
                    .setOtelSpanId(contextData == null ? null : contextData.get(MdcConstant.OTEL_SPAN_ID));
            if (event.getThrown() != null) {
                target.setStacktrace(StackTraces.stacktraceOf(event.getThrown()));
            }
            sink.accept(target);
        } catch (Throwable ignored) {
            // 桥接失败不影响业务日志
        }
    }
}
