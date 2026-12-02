package com.chua.starter.queue.socket;

import com.chua.common.support.concurrent.dispatcher.message.MessageQueueTemplate;
import com.chua.socket.support.configuration.SocketConfiguration;
import com.chua.socket.support.session.SocketSessionTemplate;
import com.chua.starter.queue.configuration.QueueAutoConfiguration;
import com.chua.starter.queue.properties.QueueProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * 消息队列到 Socket 的桥接（内置于 queue-starter）。
 *
 * <p>本桥接负责订阅和消息确认；业务消息保留 module、event、data、dataId 和已有时间戳。
 * Socket 未启用时消费后跳过广播，不影响队列和业务主链路。宿主未引入 socket-starter 时
 * 整个配置在 {@link ConditionalOnClass} 处跳过，不会让队列启动失败。</p>
 *
 * @author CH
 * @since 4.0.0.42
 */
@AutoConfiguration(after = {SocketConfiguration.class, QueueAutoConfiguration.class})
@ConditionalOnClass(name = "com.chua.socket.support.session.SocketSessionTemplate")
@ConditionalOnProperty(prefix = "plugin.queue", name = "enable", havingValue = "true", matchIfMissing = true)
public class SocketQueueAutoConfiguration {

    /**
     * 注册唯一的 socket:push 消费器。
     *
     * @param socketTemplateProvider Socket 会话模板
     * @param objectMapper 消息载荷解析器
     * @param messageTemplateProvider 队列模板
     * @param payloadModeProvider 消费方声明的载荷协议，缺省使用通用消息信封
     * @param queuePropertiesProvider 队列类型与启用状态
     * @return 队列桥接器
     */
    @Bean
    @ConditionalOnMissingBean(SocketQueueBridge.class)
    public SocketQueueBridge socketQueueBridge(ObjectProvider<SocketSessionTemplate> socketTemplateProvider,
                                             ObjectMapper objectMapper,
                                             ObjectProvider<MessageQueueTemplate> messageTemplateProvider,
                                             ObjectProvider<SocketQueueBridge.PayloadMode> payloadModeProvider,
                                             ObjectProvider<QueueProperties> queuePropertiesProvider) {
        SocketQueueBridge.PayloadMode mode = payloadModeProvider.getIfAvailable(
                () -> SocketQueueBridge.PayloadMode.ENVELOPE);
        MessageQueueTemplate template = null;
        if (mode == SocketQueueBridge.PayloadMode.PASSTHROUGH) {
            template = messageTemplateProvider.getIfAvailable();
        } else {
            QueueProperties properties = queuePropertiesProvider.getIfAvailable();
            if (properties != null && properties.isEnable()) {
                for (MessageQueueTemplate candidate : messageTemplateProvider) {
                    if (properties.getType().equals(candidate.getType())) {
                        template = candidate;
                    }
                }
            }
        }
        return new SocketQueueBridge(socketTemplateProvider, objectMapper, template, mode);
    }
}
