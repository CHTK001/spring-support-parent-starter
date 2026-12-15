package com.chua.starter.oauth.client.support.configuration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.serviceinfo.ServiceInfoContributor;
import com.chua.starter.common.support.serviceinfo.ServiceInfoRegistry;
import com.chua.starter.oauth.client.support.appkey.AiAppKeySupport;
import com.chua.starter.oauth.client.support.filter.AuthFilter;
import com.chua.starter.oauth.client.support.interceptor.PermissionInterceptor;
import com.chua.starter.oauth.client.support.exception.OauthExceptionAdvice;
import com.chua.starter.oauth.client.support.interceptor.TokenForTypeInterceptor;
import com.chua.starter.oauth.client.support.oauth.OauthAuthService;
import com.chua.starter.oauth.client.support.properties.AuthClientProperties;
import com.chua.starter.oauth.client.support.provider.UserStatisticProvider;
import com.chua.starter.oauth.client.support.ratelimit.RateLimitFilter;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.oauth.client.support.policy.OauthPolicyModule;
import com.chua.starter.oauth.client.support.runtime.OauthClientRuntimeContext;
import com.chua.starter.oauth.client.support.web.WebRequest;
import org.springframework.beans.factory.ObjectProvider;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.BeanDefinitionRegistryPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.List;

/**
 * o认证客户端自动配置类
 *
 * 提供o认证客户端的完整配置，包括：
 * 1. 认证服务配置
 * 2. 过滤器配置
 * 3. Principal支持
 * 4. httpservlet请求增强
 * 5. 权限拦截器配置
 *
 * @since 2022/7/23 8:51
 * @author CH
 */
@Slf4j
@ConditionalOnProperty(prefix = "plugin.oauth", name = "enable", havingValue = "true", matchIfMissing = true)
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ AuthClientProperties.class })
public class AuthClientConfiguration
        implements ApplicationContextAware, BeanDefinitionRegistryPostProcessor, WebMvcConfigurer {

    /**
     * Spring 管理的 认证客户端属性 Bean
     * 确保与 whitelist文件watcher 使用同一个实例
     */
    private AuthClientProperties authProperties;
    
    /**
     * Application上下文
    */
    private ApplicationContext applicationContext;

    /**
     * o认证认证服务
     *
     * 提供用户认证和权限管理功能，集成o认证用户信息。
     * 支持获取当前用户信息、角色验证、权限检查等功能。
     *
     * @return OAuth认证服务实例
     */
    @Bean(name = "authService")
    @Primary
    public AuthService authService() {
        /**
         * OAuth认证服务。
         * @return oauth认证服务的结果
         */
        return new OauthAuthService();
    }

    /**
     * 权限拦截器
     *
     * 提供基于注解的权限控制功能，支持方法级别的权限验证。
     * 集成o认证用户信息进行权限检查。
     *
     * @return 权限拦截器实例
     */
    @Bean
    @ConditionalOnMissingBean
    public PermissionInterceptor permissionProxyFactoryBean() {
        /**
         * 权限拦截器。
         * @return 权限拦截器的结果
         */
        return new PermissionInterceptor();
    }

    /**
     * o认证 异常全局处理器
     * <p>
     * 本模块不在业务应用的组件扫描范围内，故显式装配，令权限拦截器抛出的
     * {@link OauthException} 按自带状态码返回而不是退化为 500。
     * </p>
     *
     * @return 认证异常处理器实例
     */
    @Bean
    @ConditionalOnMissingBean
    public OauthExceptionAdvice oauthExceptionAdvice() {
        return new OauthExceptionAdvice();
    }

    /**
     * 令牌类型拦截器
     *
     * 提供基于令牌类型的拦截功能，支持不同类型令牌的处理。
     * 根据@令牌for类型注解自动处理令牌类型转换和验证。
     *
     * @return Token类型拦截器实例
     */
    @Bean
    @ConditionalOnMissingBean
    public TokenForTypeInterceptor tokenForTypeInterceptor() {
        /**
         * 令牌for类型拦截器。
         * @return 令牌for类型拦截器的结果
         */
        return new TokenForTypeInterceptor();
    }

    /**
     * 用户统计提供者
     *
     * 提供用户统计和临时数据处理功能。
     *
     * @return 用户统计提供者实例
     */
    @Bean
    @ConditionalOnProperty(name = "plugin.oauth.temp.open", havingValue = "true", matchIfMissing = false)
    public UserStatisticProvider tempProvider() {
        OauthClientRuntimeContext.setAuthClientProperties(getSpringBean());
        /**
         * 用户statistic提供者。
         * @return 用户statistic提供者的结果
         */
        return new UserStatisticProvider();
    }

    /**
     * o认证认证过滤器注册
     *
     * 注册o认证认证过滤器，提供以下功能：
     * 1. 用户身份验证
     * 2. Principal支持（Java.安全性.Principal）
     * 3. httpservlet请求增强（是否用户入角色、获取认证类型、logout、login）
     * 4. 会话管理
     * 5. 用户信息存储
     *
     * 过滤器会创建o认证httpservlet请求包装器来增强httpservlet请求，
     * 使其支持标准的Java EE安全API。
     *
     * @param requestMappingHandlerMapping Spring MVC请求映射处理器
     * @return 过滤器注册Bean
     */
    @Bean("authFilterFilterRegistrationBean")
    @ConditionalOnMissingClass("com.chua.starter.oauth.server.support.SsoServer")
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    public FilterRegistrationBean<AuthFilter> authFilterFilterRegistrationBean(
            RequestMappingHandlerMapping requestMappingHandlerMapping) {
        AuthClientProperties authClientProperties = getSpringBean();
        log.info("[AuthClientConfiguration] 初始化认证过滤器 - 协议: {}, 地址: {}, enable: {}",
                authClientProperties.getProtocol(),
                authClientProperties.getAddress(),
                authClientProperties.isEnable());
        OauthClientRuntimeContext.setAuthClientProperties(authClientProperties);
 // 使用注入的 认证客户端属性 Bean，确保与 whitelist文件watcher 同一实例
        FilterRegistrationBean<AuthFilter> authFilterFilterRegistrationBean = new FilterRegistrationBean<>();
        // 认证必须跑在其它业务过滤器之前：AuthFilter 会把 username/userId 写进 request，
        // 下游的策略限流过滤器(PolicyRateLimitFilter, order = LOWEST_PRECEDENCE - 1)依赖它取账号。
        // 原来这里也是 LOWEST_PRECEDENCE，而过滤器是「order 小的先跑」，
        // 于是认证排在策略过滤器之后，账号维度限流与账号黑名单拿不到账号、对真实流量全部失效。
        // 往前挪 10 位给业务过滤器留出后置空间。
        authFilterFilterRegistrationBean.setOrder(Ordered.LOWEST_PRECEDENCE - 10);
        authFilterFilterRegistrationBean.setUrlPatterns(authClientProperties.getBlockAddress());
        authFilterFilterRegistrationBean.setName("authFilterFilterRegistrationBean");
        authFilterFilterRegistrationBean.setAsyncSupported(true);
        // 使用 Spring Bean 确保白名单更新能被感知
        authFilterFilterRegistrationBean.setFilter(authFilter(requestMappingHandlerMapping));

        return authFilterFilterRegistrationBean;
    }

    /**
     * o认证 认证过滤器 Bean
     * <p>
     * 作为 Spring Bean 暴露，支持注入后动态添加/删除白名单规则：
     * <ul>
     *     <li>{@link AuthFilter#addWhitelist(String)} - 动态添加白名单规则</li>
     *     <li>{@link AuthFilter#removeWhitelist(String)} - 动态删除白名单规则</li>
     *     <li>{@link AuthFilter#clearWhitelist()} - 清空动态白名单</li>
     * </ul>
     * </p>
     *
     * @param requestMappingHandlerMapping Spring MVC请求映射处理器
     * @return 认证过滤器实例
     */
    @Bean
    @ConditionalOnMissingClass("com.chua.starter.oauth.server.support.SsoServer")
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    public AuthFilter authFilter(RequestMappingHandlerMapping requestMappingHandlerMapping) {
        /**
         * 认证过滤器。
         * @param WebRequest(getSpringBean( web请求(获取springBean(
         * @return 认证过滤器的结果
         */
        return new AuthFilter(new WebRequest(getSpringBean()), requestMappingHandlerMapping);
    }

    /**
     * OAuth 策略模块（注册进统一策略中心）：只管可热更的动态白名单与内置白名单开关，
     * 装配期配置如实回执需重启。宿主未装策略中心时本 Bean 仍可独立存在，不影响鉴权。
     *
     * @param properties OAuth 配置持有者
     * @param authFilterProvider AuthFilter（可缺失时直写属性）
     * @return 策略模块
     */
    @Bean
    @ConditionalOnMissingBean(OauthPolicyModule.class)
    public PolicyModule oauthPolicyModule(AuthClientProperties properties,
                                          ObjectProvider<AuthFilter> authFilterProvider) {
        return new OauthPolicyModule(properties, authFilterProvider);
    }

    /**
     * o认证 限流过滤器注册
     * <p>
     * 置于最高优先级，在认证过滤器之前对包括未认证流量在内的所有请求执行限流检查。
     * </p>
     *
     * @param authClientProperties 客户端配置
     * @return 过滤器注册Bean
     */
    @Bean("rateLimitFilterRegistrationBean")
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    public FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistrationBean() {
        AuthClientProperties authClientProperties = getSpringBean();
        FilterRegistrationBean<RateLimitFilter> registrationBean = new FilterRegistrationBean<>();
        registrationBean.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registrationBean.setUrlPatterns(authClientProperties.getBlockAddress());
        registrationBean.setName("rateLimitFilter");
        registrationBean.setAsyncSupported(true);
        registrationBean.setFilter(new RateLimitFilter(authClientProperties));
        if (authClientProperties.getRateLimit() != null && authClientProperties.getRateLimit().isEnable()) {
            log.info("[AuthClientConfiguration] OAuth限流已启用 - 接口QPS: {}/s, 登录IP限流: {}次/{}s, 账号锁定: 失败{}次锁{}分钟",
                    authClientProperties.getRateLimit().getApi().getQps(),
                    authClientProperties.getRateLimit().getLogin().getIpLimit(),
                    authClientProperties.getRateLimit().getLogin().getIpWindowSeconds(),
                    authClientProperties.getRateLimit().getLogin().getAccountFailLimit(),
                    authClientProperties.getRateLimit().getLogin().getAccountLockMinutes());
        }
        return registrationBean;
    }

    @Override
    /**
     * 设置application上下文
     * @param applicationContext 参数
     * @return 返回值
     * @throws BeansException 异常
    */
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.applicationContext = applicationContext;
        OauthClientRuntimeContext.setApplicationContext(applicationContext);
        OauthClientRuntimeContext.setEnvironment(applicationContext.getEnvironment());
        // 使用 Binder 创建初始配置，后续会被 Spring Bean 替换
        this.authProperties = Binder.get(applicationContext.getEnvironment()).bindOrCreate(AuthClientProperties.PRE,
                AuthClientProperties.class);
        log.info("[AuthClientConfiguration] setApplicationContext Binder - 协议: {}, 地址: {}",
                this.authProperties.getProtocol(), this.authProperties.getAddress());
        OauthClientRuntimeContext.setAuthClientProperties(this.authProperties);
    }
    
    /**
     * 获取 o认证 客户端配置实例
     * <p>
     * 优先使用 Spring 管理的 {@link AuthClientProperties} Bean，若该 Bean 因过早实例化未完成
     * 配置绑定，则回退到 Binder 绑定成功的实例，确保 协议/地址/whitelist 等配置有效。
     * </p>
     * @return 获取springBean的结果
     */
    private AuthClientProperties getSpringBean() {
        try {
            AuthClientProperties bean = applicationContext.getBean(AuthClientProperties.class);
            if (null == bean.getAddress() && null != this.authProperties && null != this.authProperties.getAddress()) {
                log.debug("[AuthClientConfiguration] AuthClientProperties Bean 未绑定配置，回退到 Binder 实例 - 协议: {}, 地址: {}",
                        this.authProperties.getProtocol(), this.authProperties.getAddress());
                return this.authProperties;
            }
            return bean;
        } catch (Exception e) {
            return authProperties;
        }
    }

    @Override
    /**
     * 添加参数解析器
     * @param resolvers 参数
     * @return 返回值
    */
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        // 使用 Spring Bean 确保白名单更新能被感知
        AuthClientProperties props = getSpringBean();
        var webRequest = new WebRequest(props);
        var beanFactory = OauthClientRuntimeContext.getBeanFactory();
        UserRequestHandlerMethodArgumentResolver userResolver = new UserRequestHandlerMethodArgumentResolver(webRequest);
        userResolver.setConfigurableBeanFactory(beanFactory);
        TokenRequestHandlerMethodArgumentResolver tokenResolver = new TokenRequestHandlerMethodArgumentResolver(webRequest);
        tokenResolver.setConfigurableBeanFactory(beanFactory);
        resolvers.add(userResolver);
        resolvers.add(tokenResolver);
    }

    @Override
    /**
     * Post处理Beandefinitionregistry
     * @param registry 参数
     * @return 返回值
     * @throws BeansException 异常
    */
    public void postProcessBeanDefinitionRegistry(BeanDefinitionRegistry registry) throws BeansException {
        // WebRequest 改由下方 @Bean 方法注册：AOT 不支持在 BeanDefinition 里直接塞对象值，
        // 后处理阶段只保留注册表后处理的空实现。
    }

    /**
     * Web 请求门面：供认证过滤器与 MVC 参数解析器共用同一配置实例。
     *
     * @param authClientProperties Spring 管理的认证客户端配置
     * @return Web 请求门面实例
     */
    @Bean
    @ConditionalOnMissingBean(WebRequest.class)
    public WebRequest webRequest(AuthClientProperties authClientProperties) {
        return new WebRequest(authClientProperties);
    }

    @Override
    /**
     * Post处理Bean工厂
     * @param beanFactory 参数
     * @return 返回值
     * @throws BeansException 异常
    */
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        OauthClientRuntimeContext.setBeanFactory(beanFactory);
 // BDRPP 阶段 @配置属性 Bean 可能尚未完成绑定，优先使用 Binder 绑定成功的实例。
 // 此处绝不可调用 getSpringBean()：该阶段配置绑定处理器尚未注册，getBean 会提前实例化
 // AuthClientProperties 单例并缓存，令其永久停留在默认值（协议 tcp、临时账号默认口令）。
        AuthClientProperties bean = null != this.authProperties ? this.authProperties : getSpringBean();
        log.info("[AuthClientConfiguration] postProcessBeanFactory - 协议: {}, 地址: {}", bean.getProtocol(), bean.getAddress());
        OauthClientRuntimeContext.setAuthClientProperties(bean);
    }

    @Bean
    @ConditionalOnMissingBean
    /**
     * whitelist文件watcher
     *
     * @param authClientProperties 认证客户端属性
     * @return whitelist文件watcher的结果
     */
    public WhitelistFileWatcher whitelistFileWatcher(AuthClientProperties authClientProperties) {
        /**
         * whitelist文件watcher。
         * @param authClientProperties 认证客户端属性
         * @return whitelist文件watcher的结果
         */
        return new WhitelistFileWatcher(authClientProperties);
    }

    /**
     * AI appKey 本地认证支持
     * <p>
     * appKey 台账属于 AI 模块，本类只做启用判定与委派，台账查询通过
     * {@link com.chua.starter.common.support.appkey.AppKeyAuthenticator} 契约由 AI 模块提供，
     * 不直连 AI 的持久层。仅在 {@code plugin.oauth.ai-app-key.enabled=true} 时装配。
     * </p>
     *
     * @param authClientProperties  o认证 客户端配置
     * @param authenticatorProvider appKey 台账认证实现（AI 模块提供，可为空）
     * @return AI appKey 认证支持实例
     */
    @Bean
    @ConditionalOnProperty(prefix = "plugin.oauth.ai-app-key", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean
    public AiAppKeySupport aiAppKeySupport(AuthClientProperties authClientProperties,
                                           org.springframework.beans.factory.ObjectProvider<com.chua.starter.common.support.appkey.AppKeyAuthenticator> authenticatorProvider) {
        AiAppKeySupport support = new AiAppKeySupport(authClientProperties, authenticatorProvider);
        AiAppKeySupport.register(support);
        log.info("[AuthClientConfiguration] 已启用 AI AppKey 本地认证 - 台账由 AI 模块提供");
        return support;
    }

    @Bean
    /**
     * 认证客户端服务信息contributor
     *
     * @return 认证客户端服务信息contributor的结果
     */
    public ServiceInfoContributor authClientServiceInfoContributor() {
        return registry -> {
            registry.registerEndpoint("认证授权", "认证接口", "/auth/**", "认证接口");
            registry.registerFlag("oauth", "认证授权", true, "OAuth认证模块");
        };
    }
}