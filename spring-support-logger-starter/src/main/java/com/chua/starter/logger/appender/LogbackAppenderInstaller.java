package com.chua.starter.logger.appender;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.Logger;
import com.chua.starter.logger.event.LoggerEvent;
import lombok.extern.slf4j.Slf4j;

import java.util.function.Consumer;

/**
 * Logback 绑定安装器：把 {@link LogbackBridgeAppender} 挂到根 Logger。
 *
 * <p>仅当当前 slf4j 绑定确实是 Logback（{@code LoggerFactory.getILoggerFactory()}
 * 返回 {@link LoggerContext}）时才安装，避免 classpath 上同时存在多个绑定时挂错。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class LogbackAppenderInstaller implements LoggerAppenderInstaller {

    /**
     * classpath 探测类
     */
    public static final String PROBE_CLASS = "ch.qos.logback.classic.LoggerContext";

    /**
     * 桥接 Appender 名
     */
    public static final String APPENDER_NAME = "LoggerEventCollectorAppender";

    private LogbackBridgeAppender appender;
    private LogbackTraceContextFilter traceContextFilter;
    private LoggerContext context;

    @Override
    public String framework() {
        return "logback";
    }

    @Override
    public boolean isAvailable() {
        try {
            Class.forName(PROBE_CLASS, false, LogbackAppenderInstaller.class.getClassLoader());
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    @Override
    public synchronized boolean install(Consumer<LoggerEvent> sink) {
        if (isInstalled()) {
            return true;
        }
        uninstall();
        try {
            org.slf4j.ILoggerFactory factory = org.slf4j.LoggerFactory.getILoggerFactory();
            if (!(factory instanceof LoggerContext)) {
                log.debug("[logger] slf4j 绑定不是 Logback（{}），跳过 Logback 安装", factory.getClass().getName());
                return false;
            }
            context = (LoggerContext) factory;
            appender = new LogbackBridgeAppender(APPENDER_NAME, sink);
            appender.setContext(context);
            appender.start();
            traceContextFilter = new LogbackTraceContextFilter(appender);
            traceContextFilter.setContext(context);
            traceContextFilter.start();
            context.addTurboFilter(traceContextFilter);
            Logger root = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
            for (Logger logger : context.getLoggerList()) {
                if (logger != root && !logger.isAdditive()) {
                    logger.addAppender(appender);
                }
            }
            root.addAppender(appender);
            log.info("[logger] Logback 桥接 Appender 已挂载到 ROOT");
            return true;
        } catch (Throwable e) {
            uninstall();
            log.warn("[logger] Logback Appender 安装失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public synchronized void uninstall() {
        LoggerContext installedContext = context;
        LogbackTraceContextFilter installedFilter = traceContextFilter;
        LogbackBridgeAppender installedAppender = appender;
        traceContextFilter = null;
        appender = null;
        context = null;

        if (installedFilter != null) {
            try {
                installedFilter.stop();
            } catch (Throwable e) {
                log.debug("[logger] Logback TurboFilter 停止失败（忽略）: {}", e.getMessage());
            }
            try {
                if (installedContext != null) {
                    installedContext.getTurboFilterList().remove(installedFilter);
                }
            } catch (Throwable e) {
                log.debug("[logger] Logback TurboFilter 摘除失败（忽略）: {}", e.getMessage());
            }
        }
        if (installedAppender != null) {
            if (installedContext != null) {
                try {
                    for (Logger logger : installedContext.getLoggerList()) {
                        try {
                            logger.detachAppender(installedAppender);
                        } catch (Throwable e) {
                            log.debug("[logger] Logback Appender 从 Logger 摘除失败（忽略）: {}", e.getMessage());
                        }
                    }
                } catch (Throwable e) {
                    log.debug("[logger] Logback Logger 列表读取失败（忽略）: {}", e.getMessage());
                }
            }
            try {
                installedAppender.stop();
            } catch (Throwable e) {
                log.debug("[logger] Logback Appender 停止失败（忽略）: {}", e.getMessage());
            }
        }
    }

    private boolean isInstalled() {
        if (context == null || appender == null || traceContextFilter == null
                || !appender.isStarted() || !traceContextFilter.isStarted()) {
            return false;
        }
        try {
            Logger root = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
            return root.getAppender(APPENDER_NAME) == appender;
        } catch (Throwable e) {
            return false;
        }
    }
}
