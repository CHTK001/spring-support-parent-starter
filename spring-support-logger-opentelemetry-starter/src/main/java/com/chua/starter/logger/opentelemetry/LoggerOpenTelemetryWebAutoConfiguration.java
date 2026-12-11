package com.chua.starter.logger.opentelemetry;

import com.chua.opentelemetry.support.client.OpenTelemetryClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * 请求级 Span 埋点装配（仅 Servlet Web 环境）。
 *
 * <p>顺序放在最前置附近，保证业务日志产生前活动 Span 已经就位；actuator 等路径默认跳过。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration(after = LoggerOpenTelemetryAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = "org.springframework.web.filter.OncePerRequestFilter")
@ConditionalOnProperty(prefix = "plugin.logger.opentelemetry", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnProperty(prefix = "plugin.logger.opentelemetry", name = "instrument-http", havingValue = "true", matchIfMissing = true)
public class LoggerOpenTelemetryWebAutoConfiguration {

    /**
     * 注册 HTTP Span 过滤器。
     *
     * @param client     OpenTelemetry 客户端
     * @param properties 配置（读取忽略路径）
     * @return 过滤器注册
     */
    @Bean
    @ConditionalOnMissingBean(name = "loggerHttpSpanFilter")
    public FilterRegistrationBean<LoggerHttpSpanFilter> loggerHttpSpanFilter(OpenTelemetryClient client,
                                                                             LoggerOpenTelemetryProperties properties) {
        FilterRegistrationBean<LoggerHttpSpanFilter> registration =
                new FilterRegistrationBean<>(new LoggerHttpSpanFilter(client, properties.getIgnorePaths()));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.setName("loggerHttpSpanFilter");
        return registration;
    }
}
