package com.chua.starter.queue.configuration;

import com.chua.common.support.concurrent.dispatcher.DispatcherConfig;
import com.chua.common.support.concurrent.dispatcher.provider.MemoryDispatcherProvider;
import com.chua.common.support.concurrent.dispatcher.message.MessageTemplate;
import com.chua.starter.queue.properties.DeadLetterProperties;
import com.chua.starter.queue.properties.QueueProperties;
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
@ConditionalOnProperty(prefix = DeadLetterProperties.PREFIX, name = "enable", havingValue = "true")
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
    public DeadLetterTemplate deadLetterTemplate(@Autowired(required = false) MessageTemplate mainMessageTemplate) {
        // 创建死信队列底层存储
        MessageTemplate dlqStorage = createDlqStorage();

 // 使用 全部参数constructor 创建配置对象
        var config = new DeadLetterTemplate.DeadLetterConfig(
                deadLetterProperties.getMaxRetries(),
                java.time.Duration.ofSeconds(deadLetterProperties.getRetryDelaySeconds()),
                java.time.Duration.ofSeconds(deadLetterProperties.getMaxRetryDelaySeconds()),
                deadLetterProperties.isExponentialBackoff(),
                deadLetterProperties.getBackoffMultiplier()
        );

        // 如果有主队列，使用主队列作为消息源；否则使用死信队列存储
        MessageTemplate sourceTemplate = mainMessageTemplate != null ? mainMessageTemplate : dlqStorage;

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
     * 死信存储与主队列同源：统一走 utils 的 {@link MemoryDispatcherProvider} 内存分发器，
     * 目的地按死信前缀区分，不再维护独立的本地总线实现。
     * </p>
     *
     * @return 死信队列存储模板
     */
    private MessageTemplate createDlqStorage() {
        String type = deadLetterProperties.getType();
        log.info("[Queue] 死信队列存储使用内存分发器, 配置类型: {}", type);
        return new DispatcherTemplate(
                new MemoryDispatcherProvider(DispatcherConfig.builder().build()),
                type == null || type.isBlank() ? "local" : type,
                true,
                deadLetterProperties.getDelayThreads());
    }
}
