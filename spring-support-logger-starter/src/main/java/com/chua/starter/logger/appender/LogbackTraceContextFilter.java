package com.chua.starter.logger.appender;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.turbo.TurboFilter;
import ch.qos.logback.core.spi.FilterReply;
import com.chua.starter.logger.context.SkywalkingTraceContext;
import org.slf4j.Marker;

/**
 * 在 Logback 生产线程创建事件前刷新 SkyWalking MDC，不改变日志级别或过滤结论。
 */
public class LogbackTraceContextFilter extends TurboFilter {

    private final LogbackBridgeAppender appender;

    public LogbackTraceContextFilter(LogbackBridgeAppender appender) {
        this.appender = appender;
    }

    @Override
    public FilterReply decide(Marker marker, Logger logger, Level level, String format,
                              Object[] params, Throwable throwable) {
        if (isStarted()) {
            try {
                attachToNonAdditiveLogger(logger);
            } catch (Throwable ignored) {
                // Appender 自动补挂失败不得影响原始日志链路。
            }
            SkywalkingTraceContext.captureIfAvailable();
        }
        return FilterReply.NEUTRAL;
    }

    private void attachToNonAdditiveLogger(Logger logger) {
        if (logger == null) {
            return;
        }
        Logger target = logger;
        LoggerContext loggerContext = getContext() instanceof LoggerContext context ? context : null;
        while (target.isAdditive()) {
            String name = target.getName();
            int parentSeparator = name.lastIndexOf('.');
            if (loggerContext == null || parentSeparator < 0) {
                target = loggerContext == null ? target : loggerContext.getLogger(Logger.ROOT_LOGGER_NAME);
                break;
            }
            target = loggerContext.getLogger(name.substring(0, parentSeparator));
        }
        if (target.getAppender(appender.getName()) == null) {
            synchronized (target) {
                if (target.getAppender(appender.getName()) == null) {
                    target.addAppender(appender);
                }
            }
        }
    }
}
