package com.chua.starter.ip.support.configuration;

import com.chua.starter.ip.support.controller.IpLookupV2Controller;
import com.chua.starter.ip.support.properties.IpProperties;
import com.chua.starter.ip.support.service.IpResolveService;
import com.chua.starter.ip.support.service.impl.IpResolveServiceImpl;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * IP 转物理地址（归属地）自动配置。
 *
 * <p>宿主引入 {@code spring-support-ip-starter} 即获得完整能力，零装配代码：</p>
 * <ul>
 *   <li>{@link IpResolveService}：统一解析服务（懒加载解析器 + 有界缓存 + 守护线程池 +
 *       同 IP 并发合并），日志、登录审计、用户资料、AI 用量等调用方注入它；</li>
 *   <li>{@link IpLookupV2Controller}：{@code /v2/ip/lookup}，仅在 Servlet Web 宿主注册。</li>
 * </ul>
 *
 * <p>不按 {@code plugin.ip.enable} 条件注册 Bean：关掉开关时端点与服务仍在容器里，
 * 由 {@link IpResolveService} 直接返回可读的「未启用」失败，避免调用方因缺 Bean 启动失败。
 * 宿主要自定义实现时用同名 {@code @Bean} 或 {@code @Primary} 覆盖，本配置的
 * {@code @ConditionalOnMissingBean} 让位。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@AutoConfiguration
@EnableConfigurationProperties(IpProperties.class)
public class IpAutoConfiguration {

    /**
     * IP 归属地统一解析服务（懒加载 + 异步 + 进程内缓存）。
     *
     * @param properties 配置属性
     * @return 解析服务
     */
    @Bean
    @ConditionalOnMissingBean
    public IpResolveService ipResolveService(IpProperties properties) {
        return new IpResolveServiceImpl(properties);
    }

    /**
     * IP 归属地查询端点。
     *
     * @param ipResolveService 统一解析服务
     * @return 控制器
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    public IpLookupV2Controller ipLookupV2Controller(IpResolveService ipResolveService) {
        return new IpLookupV2Controller(ipResolveService);
    }
}
