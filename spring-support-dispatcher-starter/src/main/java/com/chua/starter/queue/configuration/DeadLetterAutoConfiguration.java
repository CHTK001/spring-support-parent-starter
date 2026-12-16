package com.chua.starter.queue.configuration;

import com.chua.common.support.concurrent.dispatcher.DispatcherConfig;
import com.chua.common.support.concurrent.dispatcher.DispatcherProvider;
import com.chua.common.support.concurrent.dispatcher.provider.MemoryDispatcherProvider;
import com.chua.common.support.concurrent.dispatcher.message.MessageQueueTemplate;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.queue.properties.DeadLetterProperties;
import com.chua.common.support.concurrent.dispatcher.message.DeadLetterTemplate;
import com.chua.common.support.concurrent.dispatcher.message.DispatcherTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 死信队列自动配置
 * <p>
 * 独立于主队列的死信队列配置，使用 plugin.dead-letter 前缀。
 * </p>
 *
 * @since 2025-12-25
 * @author CH
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(DeadLetterProperties.class)
@ConditionalOnProperty(prefix = DeadLetterProperties.PREFIX, name = "enable", havingValue = "true", matchIfMissing = true)
public class DeadLetterAutoConfiguration {

    @Autowired
    /**
     * Deadletter属性
    */
    private DeadLetterProperties deadLetterProperties;

    /**
     * 死信队列消息模板
     * @param false false
     * @return deadLetterTemplate的结果
     * @param mainMessageTemplate main消息模板，不允许为 null
     */
    @Bean(destroyMethod = "close")
    public DeadLetterTemplate deadLetterTemplate(@Autowired(required = false) MessageQueueTemplate mainMessageTemplate) {
        // 创建死信队列底层存储
        MessageQueueTemplate dlqStorage = createDlqStorage();

 // 使用 全部参数constructor 创建配置对象
        var config = new DeadLetterTemplate.DeadLetterConfig(
                deadLetterProperties.getMaxRetries(),
                java.time.Duration.ofSeconds(deadLetterProperties.getRetryDelaySeconds()),
                java.time.Duration.ofSeconds(deadLetterProperties.getMaxRetryDelaySeconds()),
                deadLetterProperties.isExponentialBackoff(),
                deadLetterProperties.getBackoffMultiplier()
        );

        // 如果有主队列，使用主队列作为消息源；否则使用死信队列存储
        MessageQueueTemplate sourceTemplate = mainMessageTemplate != null ? mainMessageTemplate : dlqStorage;

        log.info("[Queue] 创建死信队列模板, 类型: {}, 最大重试: {}",
                deadLetterProperties.getType(), deadLetterProperties.getMaxRetries());
        /**
         * deadlettertemplate。
         * @param sourceTemplate 源template
         * @param dlqStorage dlqstorage
         * @param config 配置
         * @return DeadLetterTemplate的结果
         */
        return new DeadLetterTemplate(sourceTemplate, dlqStorage, config);
    }

    /**
     * 创建死信队列底层存储
     * <p>
     * {@code plugin.queue.dead-letter.type} 直接映射 utils {@link DispatcherProvider} 的 SPI 名
     * （{@code memory} / {@code redis-bean} / {@code kafka} / …）：命中即用对应实现持久化死信，
     * 未命中或初始化失败回落内存分发器并打 WARN，不阻断启动。
     * </p>
     *
     * @return 死信队列存储模板
     */
    private MessageQueueTemplate createDlqStorage() {
        String type = deadLetterProperties.getType();
        DispatcherProvider provider = null;
        if (StringUtils.isNotEmpty(type) && !"local".equalsIgnoreCase(type)) {
            try {
                provider = ServiceProvider.of(DispatcherProvider.class)
                        .getNewExtension(type, DispatcherConfig.builder().build());
            } catch (Exception e) {
                log.warn("[Queue] 死信 DispatcherProvider 初始化失败 type={}，回落内存: {}", type, e.getMessage());
            }
        }
        if (provider == null) {
            provider = new MemoryDispatcherProvider(DispatcherConfig.builder().build());
            log.info("[Queue] 死信存储使用内存分发器（type={} 未命中或为 local）", type);
        } else {
            log.info("[Queue] 死信存储使用 DispatcherProvider: {}（type={}）",
                    provider.getClass().getSimpleName(), type);
        }
        String actualType = StringUtils.isEmpty(type) ? "memory" : type;
        return new DispatcherTemplate(provider, actualType, true, deadLetterProperties.getDelayThreads());
    }
}
