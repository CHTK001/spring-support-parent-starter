package com.chua.starter.osgi.configuration;

import com.chua.osgi.support.FelixOsgiLauncher;
import com.chua.starter.osgi.properties.OsgiProperties;
import com.chua.starter.osgi.web.OsgiHandlerAdapter;
import com.chua.starter.osgi.web.OsgiRequestMappingHandlerMapping;
import jakarta.servlet.ServletContext;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.DispatcherServlet;

/**
 * Bundle Controller 分发自动配置。
 *
 * <p>仅在 Servlet 宿主、OSGi 已启用且未开启独立 OSGi 服务器（{@code plugin.osgi.server.enabled=false}）
 * 时装配：把各 bundle 的 {@code @Controller} 以独立 MVC 子容器挂到宿主请求链。</p>
 *
 * @author CH
 * @since 4.0.0.43
 */
@AutoConfiguration(after = OsgiAutoConfiguration.class)
@ConditionalOnClass({DispatcherServlet.class, FelixOsgiLauncher.class})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnExpression("${plugin.osgi.enabled:true} and ${plugin.osgi.server.enabled:false} and ${plugin.osgi.web.enabled:true}")
public class OsgiWebAutoConfiguration {

    /**
     * 处理 bundle 内部 HandlerMethod 的适配器。
     *
     * @return bundle 请求适配器
     */
    @Bean
    public OsgiHandlerAdapter osgiHandlerAdapter() {
        return new OsgiHandlerAdapter();
    }

    /**
     * bundle 路由映射器：监听 Bundle 事件，按生命周期注册与撤销路由。
     *
     * @param launcher       OSGi 启动器
     * @param host           宿主应用上下文
     * @param servletContext 宿主的 Servlet 上下文
     * @param properties     OSGi 属性
     * @return bundle 路由映射器
     */
    @Bean
    public OsgiRequestMappingHandlerMapping osgiRequestMappingHandlerMapping(FelixOsgiLauncher launcher,
                                                                           ApplicationContext host,
                                                                           ServletContext servletContext,
                                                                           OsgiProperties properties) {
        return new OsgiRequestMappingHandlerMapping(launcher, host, servletContext, properties.getWeb());
    }
}
