package com.chua.starter.common.support.api.cors;

import com.chua.starter.common.support.serviceinfo.ServiceInfoRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.CorsFilter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * API跨域配置
 * <p>
 * 跨域过滤器改走 {@link DynamicCorsConfigurationSource}：每次请求实时读
 * {@link ApiCorsProperties} 当前值组装配置，策略中心保存后改属性即热更新生效，
 * 不再是一次性快照。来源白名单为空时仍不放行任何跨域来源（同源不受影响），
 * {@code /ws/**} 仍全放行（优先级最高，Origin 校验交 WebSocket 层）。
 * </p>
 *
 * <h3>配置示例</h3>
 * <pre>
 * plugin:
 *   api:
 *     cors:
 *       enable: true               # 开启跨域
 *       pattern:                   # 空 = 全部路径
 *         - /api/**
 *       allowed-origins:           # 空 = 不放行任何跨域来源
 *         - https://example.com
 *       allowed-methods:           # 空 = 全部方法；显式列表只放行列出的
 *         - GET
 *         - POST
 *       allow-credentials: false
 * </pre>
 *
 * @since 2024/12/07
 * @author CH
 */
@Configuration
@EnableConfigurationProperties({ApiCorsProperties.class, ApiSecurityHeaderFilter.ApiSecurityHeaderProperties.class})
@ConditionalOnProperty(name = "plugin.api.cors.enable", matchIfMissing = true, havingValue = "true")
public class ApiCorsConfiguration {

    /**
     * 日志
     */
    private static final Logger log = LoggerFactory.getLogger(ApiCorsConfiguration.class);

    /**
     * 跨域资源共享属性
     */
    private final ApiCorsProperties corsProperties;

    /**
     * 创建 apicors配置 实例
     *
     * @param corsProperties 跨域资源共享属性
     */
    public ApiCorsConfiguration(ApiCorsProperties corsProperties) {
        this.corsProperties = corsProperties;
    }

    /**
     * 安全响应头过滤器注册
     *
     * <p>与 CORS 过滤器同一生命周期开关：关掉跨域同时也关掉安全头
     * （两者都由 {@code plugin.api.cors.enable} 控制，避免出现
     * 「CORS 关了但安全头还在」这种难以排查的半开状态）。</p>
     *
     * <p>独立配置项 {@code plugin.api.security.header.enable} 可单独关闭过滤器，
     * 但它只在 cors.enable 为 true 时才被创建。</p>
     *
     * @param properties 安全响应头配置
     * @return 过滤器注册Bean
     */
    @Bean("apiSecurityHeaderFilterRegistrationBean")
    public FilterRegistrationBean<ApiSecurityHeaderFilter> apiSecurityHeaderFilterRegistrationBean(
            ApiSecurityHeaderFilter.ApiSecurityHeaderProperties properties) {
        FilterRegistrationBean<ApiSecurityHeaderFilter> registrationBean =
                new FilterRegistrationBean<>(new ApiSecurityHeaderFilter(properties));
        // 比 CORS 稍后：让 CORS 先写完 Access-Control-* 头，本过滤器只补安全头
        registrationBean.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registrationBean.addUrlPatterns("/*");
        return registrationBean;
    }

    /**
     * 跨域过滤器（动态数据源）。
     *
     * @return CorsFilter 过滤器注册Bean
     */
    @Bean("apiCorsFilterRegistrationBean")
    public FilterRegistrationBean<CorsFilter> corsFilterFilterRegistrationBean() {
        DynamicCorsConfigurationSource source = new DynamicCorsConfigurationSource(corsProperties);
        ServiceInfoRegistry.getInstance().registerFlag(
                "cors", "API控制", true, "跨域处理", null);
        CorsFilter corsFilter = new CorsFilter(source);
        FilterRegistrationBean<CorsFilter> filterRegistrationBean = new FilterRegistrationBean<>(corsFilter);
        filterRegistrationBean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        log.info("[cors] 跨域过滤器已装配（动态数据源，策略热更新生效）");
        return filterRegistrationBean;
    }
}
