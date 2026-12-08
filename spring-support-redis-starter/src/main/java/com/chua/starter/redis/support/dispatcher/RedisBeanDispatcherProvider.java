package com.chua.starter.redis.support.dispatcher;

import com.chua.common.support.concurrent.dispatcher.ConsumerDispatcherDefinition;
import com.chua.common.support.concurrent.dispatcher.DispatcherConfig;
import com.chua.common.support.concurrent.dispatcher.DispatcherDefinition;
import com.chua.common.support.concurrent.dispatcher.provider.AbstractDispatcherProvider;
import com.chua.common.support.lang.json.Json;
import com.chua.common.support.spi.annotations.Spi;
import com.chua.common.support.utils.ArrayUtils;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
public class RedisBeanDispatcherProvider extends AbstractDispatcherProvider {

    /** 当前实例注册的监听器，按订阅定义隔离。 */
    private final Map<DispatcherDefinition, List<ListenerRegistration>> registrations = new ConcurrentHashMap<>();

    /** 从宿主借用的发布模板。 */
    private volatile RedisTemplate<String, Object> template;

    /** 借用或由本实例托管的监听容器。 */
    private volatile RedisMessageListenerContainer container;

    /** 是否仅由本实例负责关闭监听容器。 */
    private volatile boolean ownsContainer;

    /** 关闭后拒绝新操作，防止重新注册监听器。 */
    private volatile boolean closed;

    /**
     * 创建分发器。
     *
     * @param config 分发配置
     */
    public RedisBeanDispatcherProvider(DispatcherConfig config) {
        super(Objects.requireNonNull(config, "分发配置不允许为空"));
    }

    @Override
    public synchronized void start() {
        ensureOpen();
        template();
        container();
    }

    @Override
    public void publish(String topic, Object body) {
        Objects.requireNonNull(topic, "发布主题不允许为空");
        ensureOpen();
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
    public synchronized void subscribe(DispatcherDefinition definition) {
        Objects.requireNonNull(definition, "订阅定义不允许为空");
        ensureOpen();
        if (registrations.containsKey(definition)) {
            return;
        }
        List<String> topics = List.copyOf(definition.getTopics());
        RedisMessageListenerContainer current = container();
        List<ListenerRegistration> registrationsForDefinition = new ArrayList<>(topics.size());
        registrations.put(definition, registrationsForDefinition);
        try {
            for (String topic : new LinkedHashSet<>(topics)) {
                MessageListener listener = (message, pattern) -> {
                    if (closed || registrations.get(definition) != registrationsForDefinition) {
                        return;
                    }
                    try {
                        definition.dispatch(decode(message, definition));
                    } catch (Exception e) {
                        log.error("[Dispatcher] redis-bean 分发失败 topic={}", topic, e);
                    }
                };
                registrationsForDefinition.add(new ListenerRegistration(topic, listener));
                current.addMessageListener(listener, new ChannelTopic(topic));
            }
        } catch (RuntimeException exception) {
            unsubscribe(definition);
            throw exception;
        }
    }

    @Override
    public synchronized void unsubscribe(DispatcherDefinition definition) {
        Objects.requireNonNull(definition, "订阅定义不允许为空");
        List<ListenerRegistration> removed = registrations.remove(definition);
        RedisMessageListenerContainer current = container;
        if (removed == null || current == null) {
            return;
        }
        for (ListenerRegistration registration : removed) {
            try {
                current.removeMessageListener(registration.listener(), new ChannelTopic(registration.topic()));
            } catch (Exception e) {
                log.warn("[Dispatcher] redis-bean 注销监听失败 topic={}", registration.topic(), e);
            }
        }
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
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
     * 确认实例仍可接收操作。
     *
     * @throws IllegalStateException 分发器已经关闭
     */
    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("redis-bean 分发器已关闭");
        }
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
            RedisTemplate candidate = context.getBeanProvider(RedisTemplate.class).getIfUnique();
            if (candidate == null) {
                candidate = beans.get("redisTemplate");
            }
            if (candidate == null && !beans.isEmpty()) {
                throw new IllegalStateException("redis-bean 无法确定发布模板，请指定 @Primary 或名为 redisTemplate 的 Bean");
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
     * 取与发布模板使用同一连接工厂的宿主监听容器；没有时基于该工厂创建托管容器。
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
            RedisConnectionFactory connectionFactory = Objects.requireNonNull(
                    template().getConnectionFactory(), "redis-bean 发布模板未配置连接工厂");
            Map<String, RedisMessageListenerContainer> beans = context.getBeansOfType(RedisMessageListenerContainer.class);
            RedisMessageListenerContainer candidate = context.getBeanProvider(RedisMessageListenerContainer.class)
                    .getIfUnique();
            if (candidate == null || candidate.getConnectionFactory() != connectionFactory) {
                candidate = beans.get("redisMessageListenerContainer");
            }
            if (candidate == null || candidate.getConnectionFactory() != connectionFactory) {
                List<RedisMessageListenerContainer> matching = beans.values().stream()
                        .filter(value -> value.getConnectionFactory() == connectionFactory)
                        .toList();
                if (matching.size() > 1) {
                    throw new IllegalStateException("redis-bean 存在多个匹配的监听容器，请指定 @Primary 或默认 Bean 名称");
                }
                candidate = matching.isEmpty() ? null : matching.getFirst();
            }
            if (candidate != null) {
                container = candidate;
                ownsContainer = false;
                return container;
            }
            RedisMessageListenerContainer created = new RedisMessageListenerContainer();
            created.setConnectionFactory(connectionFactory);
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
     * @param definition 订阅定义及消费者声明的负载类型
     * @return 解码后的对象；消费者未声明类型时使用通用 JSON 类型
     * @throws Exception 消息不是有效 JSON 或不能还原为声明类型
     */
    private Object decode(Message message, DispatcherDefinition definition) throws Exception {
        byte[] body = message.getBody();
        if (ArrayUtils.isEmpty(body)) {
            return null;
        }
        Class<?> bodyType = Object.class;
        if (definition instanceof ConsumerDispatcherDefinition<?> consumer && consumer.getBodyType() != null) {
            bodyType = consumer.getBodyType();
        }
        return Json.getMapper().readValue(body, bodyType);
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
