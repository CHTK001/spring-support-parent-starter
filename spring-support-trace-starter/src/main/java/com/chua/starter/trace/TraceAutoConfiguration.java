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
     * <p>优先级取 {@link Integer#MIN_VALUE}：链路边界必须早于其它过滤器（旧实现在
     * common-starter 里就是该值），否则前面的过滤器写日志时还没有 traceId。</p>
     *
     * @return 过滤器注册
     */
    @Bean
    public FilterRegistrationBean<MdcHandlerFilter> traceMdcFilter() {
        FilterRegistrationBean<MdcHandlerFilter> registration = new FilterRegistrationBean<>(new MdcHandlerFilter());
        registration.addUrlPatterns("/*");
        registration.setOrder(Integer.MIN_VALUE);
        registration.setName("traceMdcFilter");
        return registration;
    }
}
