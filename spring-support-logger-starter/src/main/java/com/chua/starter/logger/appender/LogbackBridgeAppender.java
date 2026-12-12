package com.chua.starter.logger.appender;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import com.chua.starter.logger.constant.MdcConstant;
import com.chua.starter.logger.context.TraceContexts;
import com.chua.starter.logger.event.LoggerEvent;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Logback 桥接 Appender：把 {@link ILoggingEvent} 转成 {@link LoggerEvent} 交给采集器。
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class LogbackBridgeAppender extends AppenderBase<ILoggingEvent> {

    private final Consumer<LoggerEvent> sink;

    /** 自建立以来收到的日志事件总数（诊断“appender 是否还在被调用”）。 */
    private final java.util.concurrent.atomic.AtomicLong appended = new java.util.concurrent.atomic.AtomicLong();
    /** 成功转发给采集器的条数。 */
    private final java.util.concurrent.atomic.AtomicLong forwarded = new java.util.concurrent.atomic.AtomicLong();
    /** 转发失败条数。 */
    private final java.util.concurrent.atomic.AtomicLong failed = new java.util.concurrent.atomic.AtomicLong();
    /** 上次统计输出与告警时间。 */
    private volatile long lastReportAt;
    /** 上次失败原因。 */
    private volatile String lastFailure;
    /** 重入保护：本 appender 自己的日志不得再进 append，否则会无限递归。 */
    private static final ThreadLocal<Boolean> REPORTING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /**
     * @param name    Appender 名
     * @param sink    事件出口
     */
    public LogbackBridgeAppender(String name, Consumer<LoggerEvent> sink) {
        setName(name);
        this.sink = sink;
    }

    @Override
    protected void append(ILoggingEvent eventObject) {
        if (Boolean.TRUE.equals(REPORTING.get())) {
            return;
        }
        appended.incrementAndGet();
        try {
            Map<String, String> mdc = TraceContexts.snapshotForEvent(eventObject.getMDCPropertyMap());
            LoggerEvent event = new LoggerEvent()
                    .setTs(eventObject.getTimeStamp())
                    .setLevel(eventObject.getLevel() == null ? "INFO" : eventObject.getLevel().toString())
                    .setThread(eventObject.getThreadName())
                    .setLogger(eventObject.getLoggerName())
                    .setMessage(eventObject.getFormattedMessage())
                    .setMdc(mdc)
                    .setTraceId(mdc == null ? null : mdc.get(MdcConstant.TRACE_ID))
                    .setSkywalkingTraceId(mdc == null ? null : mdc.get(MdcConstant.SKYWALKING_TRACE_ID))
                    .setSkywalkingSegmentId(mdc == null ? null : mdc.get(MdcConstant.SKYWALKING_SEGMENT_ID))
                    .setSkywalkingSpanId(mdc == null ? null : mdc.get(MdcConstant.SKYWALKING_SPAN_ID))
                    .setOtelTraceId(mdc == null ? null : mdc.get(MdcConstant.OTEL_TRACE_ID))
                    .setOtelSpanId(mdc == null ? null : mdc.get(MdcConstant.OTEL_SPAN_ID));
            IThrowableProxy proxy = eventObject.getThrowableProxy();
            if (proxy != null) {
                String stacktrace = ThrowableProxyUtil.asString(proxy);
                event.setStacktrace(StackTraces.truncate(stacktrace));
            }
            sink.accept(event);
            forwarded.incrementAndGet();
            reportThrottled();
        } catch (Throwable e) {
            // 桥接失败不影响业务日志，但必须能在日志里看见（限频）。
            failed.incrementAndGet();
            lastFailure = e.toString();
            reportThrottled();
        }
    }

    /** 每 60 秒最多输出一次计数；有失败时同一节流窗口内输出告警。 */
    private void reportThrottled() {
        long now = System.currentTimeMillis();
        if (now - lastReportAt < 60_000L) {
            return;
        }
        lastReportAt = now;
        REPORTING.set(Boolean.TRUE);
        try {
            if (failed.get() > 0) {
                log.warn("[logger] appender 转发失败: 收到 {} 条, 转发 {} 条, 失败 {} 条, 最近原因={}",
                        appended.get(), forwarded.get(), failed.get(), lastFailure);
            } else {
                log.info("[logger] appender 计数: 收到 {} 条, 转发 {} 条",
                        appended.get(), forwarded.get());
            }
        } finally {
            REPORTING.set(Boolean.FALSE);
        }
    }
}
