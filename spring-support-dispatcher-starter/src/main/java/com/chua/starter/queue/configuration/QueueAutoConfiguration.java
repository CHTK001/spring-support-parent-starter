package com.chua.starter.queue.configuration;

import com.chua.common.support.concurrent.dispatcher.DispatcherConfig;
import com.chua.common.support.concurrent.dispatcher.DispatcherProvider;
import com.chua.common.support.concurrent.dispatcher.provider.MemoryDispatcherProvider;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.common.support.serviceinfo.ServiceInfoContributor;
import com.chua.starter.common.support.serviceinfo.ServiceInfoRegistry;
import com.chua.common.support.concurrent.dispatcher.message.MessageQueueTemplate;
import com.chua.common.support.concurrent.dispatcher.message.MessageQueueTemplates;
import com.chua.starter.queue.properties.QueueProperties;
import com.chua.common.support.concurrent.dispatcher.message.DispatcherTemplate;
import com.chua.common.support.concurrent.dispatcher.message.DuplicateMessageFilter;
import com.chua.common.support.concurrent.dispatcher.message.GzipMessageConverter;
import com.chua.common.support.concurrent.dispatcher.message.LoggingMessageInterceptor;
import com.chua.common.support.concurrent.dispatcher.message.MessageConverter;
import com.chua.common.support.concurrent.dispatcher.message.MessageFilter;
import com.chua.common.support.concurrent.dispatcher.message.MessageInterceptor;
import com.chua.common.support.concurrent.dispatcher.message.MessageRateLimiter;
import com.chua.common.support.concurrent.dispatcher.message.MessageRouter;
import com.chua.common.support.concurrent.dispatcher.message.MessageTraceInterceptor;
import com.chua.common.support.concurrent.dispatcher.message.MetricsMessageInterceptor;
import com.chua.common.support.concurrent.dispatcher.message.SemaphoreMessageRateLimiter;
import com.chua.common.support.concurrent.dispatcher.message.TenantBasedMessageRouter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

import static com.chua.starter.common.support.logger.ModuleLog.highlight;

/**
 * 消息队列自动配置
 * <p>
 * 传输层复用 utils 的 {@link DispatcherProvider}（{@code memory} / {@code event-bean} /
 * {@code redis-bean} / {@code kafka} / {@code rabbitmq} / {@code mqtt} / {@code nats} …），
 * 本模块只提供队列语义（目的地、延迟、确认、死信、订阅生命周期）。
 * </p>
 *
 * @since 2025-12-25
 * @author CH
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(QueueProperties.class)
@ConditionalOnProperty(prefix = QueueProperties.PREFIX, name = "enable", havingValue = "true", matchIfMissing = true)
@ComponentScan("com.chua.starter.queue")
public class QueueAutoConfiguration {

    @Autowired
    /**
     * 队列属性
    */
    private QueueProperties queueProperties;

    /**
     * 多实例注册表。
     * <p>
     * 配置了 {@code plugin.queue.instances} 时每个键创建一个 {@link MessageQueueTemplate}
     * （值直接是 {@code DispatcherProvider} 的 SPI 名）；未配置时按 {@code plugin.queue.type}
     * 建一个实例。默认实例取 {@code plugin.queue.default-instance}，未指定时取第一个。
     * </p>
     *
     * @param dispatcherProviders 容器内可用的分发器 Bean
     * @return 多实例注册表
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean(MessageQueueTemplates.class)
    public MessageQueueTemplates messageQueueTemplates(ObjectProvider<DispatcherProvider> dispatcherProviders,
                                                       ConfigurableListableBeanFactory beanFactory) {
        MessageQueueTemplates registry = new MessageQueueTemplates();
        Map<String, String> instances = queueProperties.getInstances();
        if (instances == null || instances.isEmpty()) {
            String type = queueProperties.getType();
            String name = StringUtils.isEmpty(type) ? "default" : type;
            registry.register(name, createTemplate(name, type, dispatcherProviders));
        } else {
            for (Map.Entry<String, String> entry : instances.entrySet()) {
                registry.register(entry.getKey(),
                        createTemplate(entry.getKey(), entry.getValue(), dispatcherProviders));
            }
        }
        if (StringUtils.isNotEmpty(queueProperties.getDefaultInstance())) {
            registry.defaultName(queueProperties.getDefaultInstance());
        }
        // 每个实例同时注册为 Bean（names: queue.<instance>），注解监听与按名注入都能拿到；
        // 默认实例另由 messageTemplate 以 @Primary 暴露，重复引用同一对象，Map 覆盖无副作用。
        for (Map.Entry<String, MessageQueueTemplate> entry : registry.all().entrySet()) {
            beanFactory.registerSingleton("queue." + entry.getKey(), entry.getValue());
        }
        log.info("[Queue] 分发实例={} 默认={}", registry.names(), registry.defaultNameValue());
        return registry;
    }

    /**
     * 默认分发模板（按类型注入时命中它）。
     *
     * @param registry 多实例注册表
     * @return 默认实例模板
     */
    @Bean
    @Primary
    @ConditionalOnMissingBean(name = "messageTemplate")
    public MessageQueueTemplate messageTemplate(MessageQueueTemplates registry) {
        MessageQueueTemplate template = registry.defaultTemplate();
        if (template == null) {
            throw new IllegalStateException("没有可用的分发实例，请检查 plugin.queue 配置");
        }
        return template;
    }

    /**
     * 创建一个实例的模板。
     *
     * @param name               实例名
     * @param type               分发器 SPI 名
     * @param dispatcherProviders 容器内可用的分发器 Bean
     * @return 模板
     */
    private MessageQueueTemplate createTemplate(String name, String type,
                                                ObjectProvider<DispatcherProvider> dispatcherProviders) {
        DispatcherProvider provider = resolveProvider(type);
        boolean owned = provider != null;
        if (provider == null) {
            provider = dispatcherProviders.getIfAvailable();
        }
        if (provider == null) {
            provider = new MemoryDispatcherProvider(DispatcherConfig.builder().build());
            owned = true;
            log.info("[Queue] 未装配 DispatcherProvider，使用内存分发器");
        }
        int delayThreads = queueProperties.getLocal() == null ? 2 : queueProperties.getLocal().getDelayThreads();
        log.info("[Queue] 实例 {} 就绪 type={} provider={}", name, type,
                highlight(provider.getClass().getSimpleName()));
        return new DispatcherTemplate(provider, type, owned, delayThreads);
    }

    /**
     * 压缩转换器（原 {@code @Component}，随通用件下沉 utils 后在此登记，Bean 名保持不变）。
     *
     * @return 压缩转换器
     */
    @Bean
    @ConditionalOnMissingBean(name = "gzipMessageConverter")
    public MessageConverter gzipMessageConverter() {
        return new GzipMessageConverter();
    }

    /**
     * 幂等去重过滤器。
     *
     * @return 去重过滤器
     */
    @Bean
    @ConditionalOnMissingBean(name = "duplicateMessageFilter")
    public MessageFilter duplicateMessageFilter() {
        return new DuplicateMessageFilter();
    }

    /**
     * 信号量限流器。
     *
     * @return 限流器
     */
    @Bean
    @ConditionalOnMissingBean(name = "semaphoreMessageRateLimiter")
    public MessageRateLimiter semaphoreMessageRateLimiter() {
        return new SemaphoreMessageRateLimiter();
    }

    /**
     * 日志拦截器。
     *
     * @return 日志拦截器
     */
    @Bean
    @ConditionalOnMissingBean(name = "loggingMessageInterceptor")
    public MessageInterceptor loggingMessageInterceptor() {
        return new LoggingMessageInterceptor();
    }

    /**
     * 指标拦截器。
     *
     * @return 指标拦截器
     */
    @Bean
    @ConditionalOnMissingBean(name = "metricsMessageInterceptor")
    public MessageInterceptor metricsMessageInterceptor() {
        return new MetricsMessageInterceptor();
    }

    /**
     * 链路追踪拦截器。
     *
     * @return 追踪拦截器
     */
    @Bean
    @ConditionalOnMissingBean(name = "messageTraceInterceptor")
    public MessageInterceptor messageTraceInterceptor() {
        return new MessageTraceInterceptor();
    }

    /**
     * 按消息头租户标识的路由器。
     *
     * @return 租户路由器
     */
    @Bean
    @ConditionalOnMissingBean(name = "tenantBasedMessageRouter")
    public MessageRouter tenantBasedMessageRouter() {
        return new TenantBasedMessageRouter();
    }

    /**
     * 按配置的类型名解析分发器 SPI 实现。
     * <p>
     * 兼容历史默认值 {@code chronicle-queue}：去掉 {@code -queue} 后缀再按 SPI 名查找。
     * 找不到时返回 {@code null}，由调用方回落容器默认实现，不阻断应用启动。
     * </p>
     *
     * @param type 配置的类型名
     * @return 分发器实现，未命中返回 null
     */
    private DispatcherProvider resolveProvider(String type) {
        if (StringUtils.isEmpty(type) || "local".equalsIgnoreCase(type)) {
            return null;
        }
        String name = type.endsWith("-queue")
                ? type.substring(0, type.length() - "-queue".length())
                : type;
        DispatcherProvider provider;
        try {
            provider = ServiceProvider.of(DispatcherProvider.class)
                    .getNewExtension(name, DispatcherConfig.builder().build());
        } catch (Exception e) {
            log.warn("[Queue] DispatcherProvider 初始化失败 name={}（配置 type={}），回落容器默认实现: {}",
                    name, type, e.getMessage());
            return null;
        }
        if (provider == null) {
            log.warn("[Queue] 未找到 DispatcherProvider 实现 name={}（配置 type={}），回落容器默认实现", name, type);
        }
        return provider;
    }

    /**
     * 消息监听注解处理器
     *
     * @param messageTemplates 消息模板列表（可空）
     * @param eventPublisher   事件发布器
     * @return 消息监听器 Bean 后置处理器
     */
    @Bean
    @ConditionalOnMissingBean
    public MessageListenerBeanPostProcessor messageListenerBeanPostProcessor(
            @Autowired(required = false) List<MessageQueueTemplate> messageTemplates,
            @Autowired(required = false) MessageQueueTemplates registry,
            ApplicationEventPublisher eventPublisher) {
        return new MessageListenerBeanPostProcessor(messageTemplates, registry, queueProperties, eventPublisher);
    }

    @Bean
    /**
     * 队列服务信息contributor
     *
     * @return 队列服务信息contributor的结果
     */
    public ServiceInfoContributor queueServiceInfoContributor() {
        return registry -> {
            registry.registerFlag("queue", "消息队列", true, "消息队列模块");
        };
    }
}
