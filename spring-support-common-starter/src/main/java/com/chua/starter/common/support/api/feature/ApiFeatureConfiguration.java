package com.chua.starter.common.support.api.feature;

import com.chua.starter.common.support.api.annotations.ApiFeature;
import com.chua.starter.common.support.api.interceptor.ApiControlInterceptor;
import com.chua.starter.common.support.api.properties.ApiProperties;
import com.chua.starter.common.support.oauth.AuthService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.SmartInitializingSingleton;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.Environment;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;
/**
 * API 功能开关自动配置。
 *
 * <p>扫描 Spring MVC 控制器中所有 {@link ApiFeature} 注解标记的方法/类，
 * 注册到 {@link ApiFeatureManager} 中统一管理；同时注册
 * {@link ApiControlInterceptor} 拦截器，对未启用的功能开关返回 403。</p>
 *
 * <h2>启用条件</h2>
 * <pre>
 *   # application.yml
 *   plugin:
 *     api:
 *       feature:
 *         enable: true   # 默认 true
 * </pre>
 *
 * @since 2024/12/08
 * @author CH
 */
@Slf4j
@Configuration
@ConditionalOnProperty(name = "plugin.api.feature.enable", havingValue = "true", matchIfMissing = true)
public class ApiFeatureConfiguration implements WebMvcConfigurer, SmartInitializingSingleton {

    /**
     * 全路径拦截模式：拦截所有 HTTP 请求
     */
    private static final String PATH_PATTERN_ALL = "/**";

    /**
     * 排除路径：Spring Boot 默认错误页
     */
    private static final String PATH_PATTERN_ERROR = "/error";

    /**
     * 排除路径：Spring Boot Actuator 全部端点
     */
    private static final String PATH_PATTERN_ACTUATOR = "/actuator/**";

    /**
     * 日志横幅：上边框
     */
    private static final String LOG_BANNER_TOP =
            "╔══════════════════════════════════════════════════════════════════════════════";

    /**
     * 日志横幅：下边框
     */
    private static final String LOG_BANNER_BOTTOM =
            "╚══════════════════════════════════════════════════════════════════════════════";

    /**
     * 日志横幅：中间内容模板（带一个占位符用于注册数量）
     */
    private static final String LOG_BANNER_MIDDLE_TEMPLATE = "║ [功能开关]已扫描注册 {} 个 @ApiFeature 功能开关";

    /**
     * API 配置属性
     */
    private final ApiProperties apiProperties;

    /**
     * Spring 环境对象，用于读取运行时配置
     */
    private final Environment environment;

    /**
     * Spring MVC 请求映射处理器提供者，用于枚举所有控制器方法。
     *
     * <p>用 {@link ObjectProvider} 延迟取真实 Bean，而不是 {@code @Lazy} 代理：
     * AOT/native 镜像不支持运行期 CGLIB 增强，{@code @Lazy} 注入会生成
     * {@code RequestMappingHandlerMapping$$SpringCGLIB} 子类并在首次调用时失败；
     * 本类真正的<strong>使用时机</strong>在 {@link #afterSingletonsInstantiated()}，
     * 那时全部单例已就绪，直接 {@link ObjectProvider#getObject()} 取真实实例即可。
     * JVM 形态下行为不变（仍在扫描期取同一 Bean）。</p>
     */
    private final ObjectProvider<RequestMappingHandlerMapping> requestMappingHandlerMappingProvider;

    /**
     * 构造器：注入 API 配置、Spring 环境与请求映射处理器提供者。
     *
     * @param apiProperties                      API 配置属性
     * @param environment                        Spring 环境对象
     * @param requestMappingHandlerMappingProvider 请求映射处理器提供者（延迟取用，打破
     *                                          webmvcconfigurer 与自定义版本映射 Bean 的装配环）
     */
    public ApiFeatureConfiguration(ApiProperties apiProperties,
                                   Environment environment,
                                   ObjectProvider<RequestMappingHandlerMapping> requestMappingHandlerMappingProvider) {
        this.apiProperties = apiProperties;
        this.environment = environment;
        this.requestMappingHandlerMappingProvider = requestMappingHandlerMappingProvider;
    }

    /**
     * 创建 {@link ApiFeatureManager} Bean，统一管理所有 @api特征 功能开关。
     *
     * @return 功能开关管理器实例
     */
    @Bean
    public ApiFeatureManager apiFeatureManager() {
        /**
         * api特征管理器。
         * @return api特征管理器的结果
         */
        return new ApiFeatureManager();
    }

    @Autowired
    private ObjectProvider<ApiSwitchOverrideProvider> overrideProvider; // override提供者

    @Autowired
    private ObjectProvider<AuthService> authServiceProvider; // 当前身份提供者

    /**
     * 创建 {@link ApiControlInterceptor} Bean，用于拦截未启用的功能开关。
     *
     * @param featureManager 功能开关管理器
     * @return API 控制拦截器实例
     */
    @Bean
    public ApiControlInterceptor apiControlInterceptor(ApiFeatureManager featureManager) {
        /**
         * apicontrol拦截器。
         * @param apiProperties api属性
         * @param environment 环境
         * @param featureManager 特征管理器
         * @param overrideProvider override提供者
         * @param authServiceProvider 当前身份提供者
         * @return apicontrol拦截器的结果
         */
        return new ApiControlInterceptor(apiProperties, environment, featureManager, overrideProvider,
                authServiceProvider);
    }

    /**
     * 注册 API 控制拦截器，覆盖全部路径，排除错误页与 Actuator 端点。
     *
     * @param registry Spring MVC 拦截器注册表
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(apiControlInterceptor(apiFeatureManager()))
                .addPathPatterns(PATH_PATTERN_ALL)
                .excludePathPatterns(PATH_PATTERN_ERROR, PATH_PATTERN_ACTUATOR);
    }

    /**
     * 所有单例创建完成后扫描 Spring MVC 中所有 {@link ApiFeature} 注解标记的方法或类，
     * 注册到 {@link ApiFeatureManager} 中。
     *
     * <p>不能在 {@code @PostConstruct} 中执行：创建期解析 {@code RequestMappingHandlerMapping}
     * 会触发 {@code WebMvcConfigurer} 集合解析，与正在创建的自身形成循环引用。
     * 因此字段只保存 {@link ObjectProvider}，到本回调期才取真实 Bean。</p>
     *
     * <p>查找顺序：先方法级注解，再类级注解。同一功能开关 value 重复注册时，
     * 后注册的会覆盖前者。</p>
     */
    @Override
    public void afterSingletonsInstantiated() {
        /**
         * 扫描api特征。
         */
        scanApiFeatures();
    }

    /**
     * 扫描api特征。
     */
    private void scanApiFeatures() {
        List<HandlerAnnotationScanner.ScannedHandler<ApiFeature>> scanned =
                new HandlerAnnotationScanner(requestMappingHandlerMapping).scan(ApiFeature.class);
        ApiFeatureManager featureManager = apiFeatureManager();

        int count = 0;
        for (HandlerAnnotationScanner.ScannedHandler<ApiFeature> item : scanned) {
            featureManager.registerFeature(item.annotation().value(), item.annotation(),
                    item.handlerMethod(), item.mappingInfo());
            count++;
        }

        if (count > 0) {
            log.info(LOG_BANNER_TOP);
            log.info(LOG_BANNER_MIDDLE_TEMPLATE, count);
            log.info(LOG_BANNER_BOTTOM);
        }
    }
}
