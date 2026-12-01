package com.chua.starter.common.support.dispatcher;

import com.chua.common.support.concurrent.dispatcher.DispatcherConfig;
import com.chua.common.support.concurrent.dispatcher.DispatcherDefinition;
import com.chua.common.support.concurrent.dispatcher.provider.AbstractDispatcherProvider;
import com.chua.common.support.spi.annotations.Spi;
import com.chua.spring.support.configuration.SpringBeanUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationListener;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 基于 Spring 事件的 {@code event-bean} 分发器。
 * <p>
 * 复用宿主的 {@code ApplicationEventPublisher} / {@code ApplicationEventMulticaster}：
 * {@link #publish(String, Object)} 发布一个 {@link EventBeanMessage}，监听器按 topic
 * 找到已注册的 {@link DispatcherDefinition} 并回调。相比自建总线，事件收发直接走
 * Spring 容器，事务监听、异步 multicaster 等语义可继续叠加。
 * </p>
 * <p>
 * 使用 {@code ServiceProvider.of(DispatcherProvider.class).getNewExtension("event-bean", config)}
 * 获取；{@link #close()} 只移除本实例注册的监听器，不关闭宿主的 multicaster。
 * </p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Spi("event-bean")
public class EventBeanDispatcherProvider extends AbstractDispatcherProvider {

    private final List<DispatcherDefinition> definitions = new CopyOnWriteArrayList<>();

    private volatile ApplicationListener<EventBeanMessage> listener;

    /**
     * 创建分发器。
     *
     * @param config 分发配置
     */
    public EventBeanDispatcherProvider(DispatcherConfig config) {
        super(config);
    }

    @Override
    public void start() {
        ensureListener();
    }

    @Override
    public void publish(String topic, Object body) {
        Objects.requireNonNull(topic, "topic 不允许为空");
        ensureListener();
        context().publishEvent(new EventBeanMessage(this, topic, body));
    }

    @Override
    public void subscribe(DispatcherDefinition definition) {
        definitions.add(definition);
        ensureListener();
    }

    @Override
    public void unsubscribe(DispatcherDefinition definition) {
        definitions.remove(definition);
    }

    @Override
    public void close() {
        definitions.clear();
        ApplicationListener<EventBeanMessage> current = listener;
        if (current == null) {
            return;
        }
        listener = null;
        ApplicationContext applicationContext = context();
        if (applicationContext instanceof ConfigurableApplicationContext configurable) {
            configurable.removeApplicationListener(current);
        }
    }

    /**
     * 延迟注册监听器：SPI 实例化发生在容器启动早期，此时 ApplicationContext 已可用。
     */
    private void ensureListener() {
        if (listener != null) {
            return;
        }
        synchronized (this) {
            if (listener != null) {
                return;
            }
            ApplicationListener<EventBeanMessage> created = event -> {
                for (DispatcherDefinition definition : definitions) {
                    if (definition.getTopics().contains(event.topic())) {
                        definition.dispatch(event.body());
                    }
                }
            };
            ApplicationContext applicationContext = context();
            if (!(applicationContext instanceof ConfigurableApplicationContext configurable)) {
                throw new IllegalStateException("event-bean 分发器需要可配置的 Spring 应用上下文");
            }
            configurable.addApplicationListener(created);
            listener = created;
            log.info("[Dispatcher] event-bean 分发器已注册到宿主事件总线, topics={}", definitions.size());
        }
    }

    /**
     * 取宿主 ApplicationContext。
     *
     * @return 应用上下文
     */
    private ApplicationContext context() {
        ApplicationContext applicationContext = SpringBeanUtils.getApplicationContext();
        if (applicationContext == null) {
            throw new IllegalStateException("event-bean 分发器需要 Spring 应用上下文，请在 Spring 宿主中使用");
        }
        return applicationContext;
    }

    /**
     * 事件载体：主题 + 消息体。
     * <p>
     * 必须继承 {@link org.springframework.context.ApplicationEvent}：Spring 的
     * {@code ApplicationListener<E extends ApplicationEvent>} 对类型参数有此上界，
     * 普通 record 无法作为监听器类型参数。
     * </p>
     */
    public static final class EventBeanMessage extends org.springframework.context.ApplicationEvent {

        private final String topic;

        private final Object body;

        /**
         * 创建事件。
         *
         * @param source 事件源
         * @param topic  主题
         * @param body   消息体
         */
        public EventBeanMessage(Object source, String topic, Object body) {
            super(source);
            this.topic = topic;
            this.body = body;
        }

        /**
         * 主题。
         *
         * @return 主题
         */
        public String topic() {
            return topic;
        }

        /**
         * 消息体。
         *
         * @return 消息体
         */
        public Object body() {
            return body;
        }
    }
}
