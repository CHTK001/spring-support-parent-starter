package com.chua.starter.redis.support.dispatcher;

import com.chua.common.support.concurrent.dispatcher.DispatcherConfig;
import com.chua.common.support.concurrent.dispatcher.DispatcherDefinition;
import com.chua.common.support.concurrent.dispatcher.DispatcherProvider;
import com.chua.common.support.lang.json.Json;
import com.chua.common.support.spi.annotations.Spi;
import com.chua.spring.support.configuration.SpringBeanUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 复用宿主 Spring Data Redis 的 {@code redis-bean} 分发器。
 * <p>
 * 与 utils 自带的 {@code redis}（Redisson 自建连接）不同，本实现不创建任何客户端：
 * 发布走宿主 {@link RedisTemplate} 的连接，订阅复用宿主的
 * {@link RedisMessageListenerContainer}（不存在时用宿主的 {@link RedisConnectionFactory}
 * 创建一个托管容器），{@link #close()} 只注销本实例注册的监听、不关闭宿主 Bean。
 * </p>
 * <p>
 * 线上格式固定为 JSON（UTF-8），不依赖宿主模板的 valueSerializer：
 * 宿主可能配置 JDK 序列化，直接 convertAndSend 会让非 Serializable 的负载失败，
 * 也会让生产/消费两端序列化器不一致。
 * </p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Spi("redis-bean")
public class RedisBeanDispatcherProvider implements DispatcherProvider {

    private final DispatcherConfig config;

    private final Map<DispatcherDefinition, List<ListenerRegistration>> registrations = new ConcurrentHashMap<>();

    private volatile RedisTemplate<String, Object> template;

    private volatile RedisMessageListenerContainer container;

    private volatile boolean ownsContainer;

    /**
     * 创建分发器。
     *
     * @param config 分发配置
     */
    public RedisBeanDispatcherProvider(DispatcherConfig config) {
        this.config = config;
    }

    @Override
    public void start() {
        template();
        container();
    }

    @Override
    public void publish(String topic, Object body) {
        byte[] payload;
        try {
            payload = Json.getMapper().writeValueAsBytes(body);
        } catch (Exception e) {
            throw new IllegalStateException("redis-bean 消息序列化失败: " + topic, e);
        }
        template().execute((RedisCallback<Long>) connection ->
                connection.publish(topic.getBytes(StandardCharsets.UTF_8), payload));
    }

    @Override
    public void subscribe(DispatcherDefinition definition) {
        List<ListenerRegistration> registrationsForDefinition = new ArrayList<>();
        for (String topic : definition.getTopics()) {
            MessageListener listener = (message, pattern) -> {
                try {
                    definition.dispatch(decode(message));
                } catch (Exception e) {
                    log.error("[Dispatcher] redis-bean 分发失败 topic={}", topic, e);
                }
            };
            container().addMessageListener(listener, new ChannelTopic(topic));
            registrationsForDefinition.add(new ListenerRegistration(topic, listener));
        }
        registrations.put(definition, registrationsForDefinition);
    }

    @Override
    public void unsubscribe(DispatcherDefinition definition) {
        List<ListenerRegistration> removed = registrations.remove(definition);
        if (removed == null) {
            return;
        }
        for (ListenerRegistration registration : removed) {
            try {
                container().removeMessageListener(registration.listener(), new ChannelTopic(registration.topic()));
            } catch (Exception e) {
                log.warn("[Dispatcher] redis-bean 注销监听失败 topic={}", registration.topic(), e);
            }
        }
    }

    @Override
    public void close() {
        for (DispatcherDefinition definition : List.copyOf(registrations.keySet())) {
            unsubscribe(definition);
        }
        if (ownsContainer && container != null) {
            try {
                container.destroy();
            } catch (Exception e) {
                log.warn("[Dispatcher] redis-bean 关闭托管容器失败", e);
            }
            container = null;
        }
        log.info("[Dispatcher] redis-bean 分发器已关闭");
    }

    /**
     * 取宿主 RedisTemplate；没有时用宿主连接工厂建一个本地模板。
     *
     * @return RedisTemplate
     */
    @SuppressWarnings("unchecked")
    private RedisTemplate<String, Object> template() {
        RedisTemplate<String, Object> current = template;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (template != null) {
                return template;
            }
            ApplicationContext context = context();
            Map<String, RedisTemplate> beans = context.getBeansOfType(RedisTemplate.class);
            RedisTemplate candidate = beans.get("redisTemplate");
            if (candidate == null && !beans.isEmpty()) {
                candidate = beans.values().iterator().next();
            }
            if (candidate == null) {
                RedisTemplate<Object, Object> created = new RedisTemplate<>();
                created.setConnectionFactory(context.getBean(RedisConnectionFactory.class));
                created.afterPropertiesSet();
                candidate = created;
            }
            template = candidate;
            return template;
        }
    }

    /**
     * 取宿主监听容器；没有时用宿主的连接工厂创建一个（由本实例托管）。
     *
     * @return 监听容器
     */
    private RedisMessageListenerContainer container() {
        RedisMessageListenerContainer current = container;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (container != null) {
                return container;
            }
            ApplicationContext context = context();
            Map<String, RedisMessageListenerContainer> beans = context.getBeansOfType(RedisMessageListenerContainer.class);
            if (!beans.isEmpty()) {
                container = beans.values().iterator().next();
                ownsContainer = false;
                return container;
            }
            RedisMessageListenerContainer created = new RedisMessageListenerContainer();
            created.setConnectionFactory(context.getBean(RedisConnectionFactory.class));
            created.afterPropertiesSet();
            created.start();
            container = created;
            ownsContainer = true;
            log.info("[Dispatcher] redis-bean 未找到宿主监听容器，已基于宿主连接工厂创建托管容器");
            return container;
        }
    }

    /**
     * 按 JSON 解码订阅消息。
     *
     * @param message Redis 消息
     * @return 解码后的对象（对象/数组/字符串/数字）
     */
    private Object decode(Message message) throws Exception {
        byte[] body = message.getBody();
        if (body == null || body.length == 0) {
            return null;
        }
        return Json.getMapper().readValue(body, Object.class);
    }

    /**
     * 取宿主 ApplicationContext。
     *
     * @return 应用上下文
     */
    private ApplicationContext context() {
        ApplicationContext applicationContext = SpringBeanUtils.getApplicationContext();
        if (applicationContext == null) {
            throw new IllegalStateException("redis-bean 分发器需要 Spring 应用上下文，请在 Spring 宿主中使用");
        }
        return applicationContext;
    }

    /**
     * 单条监听登记。
     *
     * @param topic    主题
     * @param listener 监听器
     */
    private record ListenerRegistration(String topic, MessageListener listener) {
    }
}
