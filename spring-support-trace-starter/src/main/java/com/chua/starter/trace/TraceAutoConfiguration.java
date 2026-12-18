package com.chua.starter.trace;

import com.chua.starter.trace.filter.MdcHandlerFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;

/**
 * 链路追踪装配：控制器 + 请求边界过滤器（核心能力在 utils 追踪门户）。
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration
@ComponentScan("com.chua.starter.trace")
public class TraceAutoConfiguration {

    /**
     * 注册请求边界过滤器（开立/接续链路、写 MDC、收口时回调日志模块）。
     *
     * @return 过滤器注册
     */
    @Bean
    public FilterRegistrationBean<MdcHandlerFilter> traceMdcFilter() {
        FilterRegistrationBean<MdcHandlerFilter> registration = new FilterRegistrationBean<>(new MdcHandlerFilter());
        registration.addUrlPatterns("/*");
        registration.setOrder(-100);
        registration.setName("traceMdcFilter");
        return registration;
    }
}
