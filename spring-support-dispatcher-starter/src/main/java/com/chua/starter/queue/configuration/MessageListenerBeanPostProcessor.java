package com.chua.starter.queue.configuration;

import com.chua.common.support.reflection.ReflectUtils;
import com.chua.common.support.concurrent.dispatcher.message.Acknowledgment;
import com.chua.common.support.concurrent.dispatcher.message.Message;
import com.chua.common.support.concurrent.dispatcher.message.MessageHandler;
import com.chua.common.support.concurrent.dispatcher.message.MessageQueueTemplate;
import com.chua.common.support.concurrent.dispatcher.message.MessageQueueTemplates;
import com.chua.starter.queue.annotation.QueueEventListener;
import com.chua.starter.queue.annotation.QueueListener;
import com.chua.starter.queue.properties.QueueProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationEventPublisher;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.chua.common.support.utils.StringUtils;
import com.chua.common.support.utils.CollectionUtils;

import static com.chua.starter.common.support.logger.ModuleLog.highlight;

/**
 * 消息监听注解处理器
 * <p>
 * 扫描 @队列监听器 注解并注册监听器
 * </p>
 *
 * @since 2025-12-25
 * @author CH
 */
@Slf4j
public class MessageListenerBeanPostProcessor implements BeanPostProcessor {

    /**
     * 消息templates
    */
    private final List<MessageQueueTemplate> messageTemplates;
    private final MessageQueueTemplates registry;
    /**
     * 队列属性
    */
    private final QueueProperties queueProperties;
    /**
     * 事件publisher
    */
    private final ApplicationEventPublisher eventPublisher;
    private final Map<String, MessageQueueTemplate> templateMap = new ConcurrentHashMap<>(); // template映射

    /**
     * 创建 消息监听器Beanpost处理器 实例
     * @param messageTemplates 消息templates
     * @param registry 多实例注册表，可为空
     * @param queueProperties 队列属性
     * @param eventPublisher 事件发布
     */
    public MessageListenerBeanPostProcessor(List<MessageQueueTemplate> messageTemplates,
                                           MessageQueueTemplates registry,
                                           QueueProperties queueProperties,
                                           ApplicationEventPublisher eventPublisher) {
        this.messageTemplates = messageTemplates;
        this.registry = registry;
        this.queueProperties = queueProperties;
        this.eventPublisher = eventPublisher;
    }

    @Override
    /**
     * Post处理之后initialization
     * @param bean 对象
     * @param beanName 字符串
     * @return 返回值
     * @throws BeansException 异常
    */
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (CollectionUtils.isEmpty(messageTemplates)) {
            return bean;
        }

 // 缓存消息template：实例名优先（多实例不互相覆盖），再按传输类型登记
        if (templateMap.isEmpty()) {
            if (registry != null) {
                for (Map.Entry<String, MessageQueueTemplate> entry : registry.all().entrySet()) {
                    templateMap.put(entry.getKey(), entry.getValue());
                }
            }
            for (MessageQueueTemplate template : messageTemplates) {
                templateMap.putIfAbsent(template.getType(), template);
            }
        }

 // 扫描@队列监听器注解
        Class<?> beanClass = bean.getClass();
        for (Method method : beanClass.getDeclaredMethods()) {
            QueueListener queueListener = method.getAnnotation(QueueListener.class);
            if (queueListener != null) {
                /**
                 * 注册监听器。
                 * @param bean Bean
                 * @param method 方法
                 * @param queueListener 队列监听器
                 */
                registerListener(bean, method, queueListener);
            }

            QueueEventListener queueEventListener = method.getAnnotation(QueueEventListener.class);
            if (queueEventListener != null) {
                /**
                 * 注册事件监听器。
                 * @param bean Bean
                 * @param method 方法
                 * @param queueEventListener 队列事件监听器
                 */
                registerEventListener(bean, method, queueEventListener);
            }
        }

        return bean;
    }

    /**
     * 注册消息监听器
     * @param bean Bean
     * @param method 方法
     * @param queueListener 队列监听器
     */
    private void registerListener(Object bean, Method method, QueueListener queueListener) {
        String destination = queueListener.value();
        String group = queueListener.group();
        String type = (queueListener.type() != null && !queueListener.type().isEmpty())
                ? queueListener.type() : queueProperties.getType();
        Class<?> payloadType = queueListener.payloadType();
        boolean autoAck = queueListener.autoAck();
        int concurrency = queueListener.concurrency();

        MessageQueueTemplate template = resolveTemplate(type);
        if (template == null) {
            log.warn("No MessageQueueTemplate found for type: {}, skipping listener: {}.{}",
                    type, bean.getClass().getSimpleName(), method.getName());
            return;
        }

        // ReflectUtils.invoke 内部使用 privateLookupIn，无需 setAccessible
        MessageHandler handler = createHandler(bean, method, payloadType, autoAck);

        // 使用支持 concurrency 的方法
        if (StringUtils.isNotEmpty(group)) {
            template.subscribe(destination, group, handler, autoAck, concurrency);
        } else {
            template.subscribe(destination, handler, autoAck, concurrency);
        }

        log.info("[Queue] 注册消息监听器: {}.{} -> {} (类型: {}, autoAck: {}, concurrency: {})",
                /**
                 * highlight。
                 * @param bean.getClass( Bean.获取类(
                 */
                highlight(bean.getClass().getSimpleName()), highlight(method.getName()), 
                /**
                 * highlight。
                 * @param destination 目标
                 */
                highlight(destination), highlight(type), highlight(String.valueOf(autoAck)), 
                highlight(String.valueOf(concurrency)));
    }

    /**
     * 按注解值解析模板：优先实例名，其次传输类型，最后回落默认实例。
     *
     * @param name 注解声明的实例名或传输类型
     * @return 模板，未找到返回 null
     */
    private MessageQueueTemplate resolveTemplate(String name) {
        if (StringUtils.isEmpty(name)) {
            return registry != null ? registry.defaultTemplate() : null;
        }
        MessageQueueTemplate template = templateMap.get(name);
        if (template != null) {
            return template;
        }
        return registry != null ? registry.get(name) : null;
    }

    /**
     * 创建消息处理器
     * @param bean Bean
     * @param method 方法
     * @param payloadType payload类型
     * @param autoAck autoACK
     * @return 创建处理器的结果
     */
    private MessageHandler createHandler(Object bean, Method method, Class<?> payloadType, boolean autoAck) {
        return (message, ack) -> {
            try {
                Object[] args = resolveArguments(method, message, payloadType, ack);
                ReflectUtils.invoke(bean, method.getName(), method.getReturnType(), method.getParameterTypes(), args);
                
                // 如果自动确认，处理成功后自动确认
                if (autoAck) {
                    ack.acknowledge();
                } else {
 // 手动确认模式下，如果用户没有调用 ACK，检查是否已确认
 // 如果未确认，说明用户可能忘记调用 ACK，记录警告
                    if (!ack.isAcknowledged()) {
                        log.warn("[Queue] 消息处理完成但未确认，可能导致消息堆积。目标: {}, 消息ID: {}", 
                                message.getDestination(), message.getId());
                    }
                }
            } catch (Exception e) {
                log.error("Error handling message: {}", e.getMessage(), e);
                // 处理失败一律 nack(true) 重新入队；autoAck 只是「无需业务手动确认」，
                // 不代表失败可以吞掉。已确认的（业务自行 ack 后又抛异常）不重复处理。
                if (!ack.isAcknowledged()) {
                    ack.nack(true);
                }
            }
        };
    }

    /**
     * 解析方法参数
     * @param method 方法
     * @param message 消息
     * @param payloadType payload类型
     * @param ack ACK
     * @return resolve参数的结果
     */
    private Object[] resolveArguments(Method method, Message message, Class<?> payloadType, Acknowledgment ack) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        Object[] args = new Object[parameterTypes.length];

        for (int i = 0; i < parameterTypes.length; i++) {
            Class<?> paramType = parameterTypes[i];

            if (Acknowledgment.class.isAssignableFrom(paramType)) {
                args[i] = ack;
            } else if (Message.class.isAssignableFrom(paramType)) {
                args[i] = message;
            } else if (String.class.isAssignableFrom(paramType)) {
                args[i] = message.getPayloadAsString();
            } else if (byte[].class.isAssignableFrom(paramType)) {
                args[i] = message.getPayload();
            } else if (payloadType != Object.class && payloadType.isAssignableFrom(paramType)) {
                args[i] = message.getPayload(payloadType);
            } else {
                // 尝试反序列化为参数类型
                args[i] = message.getPayload(paramType);
            }
        }

        return args;
    }

    /**
     * 注册事件监听器
     * @param bean Bean
     * @param method 方法
     * @param queueEventListener 队列事件监听器
     */
    private void registerEventListener(Object bean, Method method, QueueEventListener queueEventListener) {
        String destination = queueEventListener.value();
        String group = queueEventListener.group();
        String type = (queueEventListener.type() != null && !queueEventListener.type().isEmpty())
            ? queueEventListener.type() : queueProperties.getType();
        Class<? extends ApplicationEvent> eventType = queueEventListener.eventType();
        boolean autoAck = queueEventListener.autoAck();
        int concurrency = queueEventListener.concurrency();
        boolean republish = queueEventListener.republish();

        MessageQueueTemplate template = resolveTemplate(type);
        if (template == null) {
            log.warn("No MessageQueueTemplate found for instance/type: {}, skipping event listener: {}.{}",
                type, bean.getClass().getSimpleName(), method.getName());
            return;
        }

        // ReflectUtils.invoke 内部使用 privateLookupIn，无需 setAccessible
        MessageHandler handler = createEventHandler(bean, method, eventType, autoAck, republish);

        // 使用支持 concurrency 的方法
        if (StringUtils.isNotEmpty(group)) {
            template.subscribe(destination, group, handler, autoAck, concurrency);
        } else {
            template.subscribe(destination, handler, autoAck, concurrency);
        }

        log.info("[Queue] 注册事件监听器: {}.{} -> {} (类型: {}, 事件: {}, autoAck: {}, concurrency: {}, republish: {})",
            /**
             * highlight。
             * @param bean.getClass( Bean.获取类(
             */
            highlight(bean.getClass().getSimpleName()), highlight(method.getName()),
            /**
             * highlight。
             * @param destination 目标
             */
            highlight(destination), highlight(type), highlight(eventType.getSimpleName()),
            /**
             * highlight。
             * @param String.valueOf(autoAck 字符串.valueof(autoACK
             */
            highlight(String.valueOf(autoAck)), highlight(String.valueOf(concurrency)),
            highlight(String.valueOf(republish)));
    }

    /**
     * 创建事件处理器
     *
     * @param bean      监听器 Bean 实例
     * @param method    监听方法
     * @param eventType 事件类型
     * @param autoAck   是否自动确认
     * @param republish 处理前是否重新发布到 Spring 事件总线
     * @return 消息处理器
     */
    private MessageHandler createEventHandler(Object bean, Method method,
                                             Class<? extends ApplicationEvent> eventType,
                                             boolean autoAck, boolean republish) {
        return (message, ack) -> {
            try {
 // 反序列化为application事件
                ApplicationEvent event = message.getPayload(eventType);

                // 如果需要重新发布到Spring事件总线
                if (republish && eventPublisher != null) {
                    eventPublisher.publishEvent(event);
                }

                // 调用方法
                Object[] args = resolveEventArguments(method, message, event, ack);
                ReflectUtils.invoke(bean, method.getName(), method.getReturnType(), method.getParameterTypes(), args);

                // 如果自动确认，处理成功后自动确认
                if (autoAck) {
                    ack.acknowledge();
                } else {
                    if (!ack.isAcknowledged()) {
                        log.warn("[Queue] 事件处理完成但未确认，可能导致消息堆积。目标: {}, 消息ID: {}",
                            message.getDestination(), message.getId());
                    }
                }
            } catch (Exception e) {
                log.error("Error handling event message: {}", e.getMessage(), e);
                // 与 createHandler 同口径：失败一律 nack(true) 重新入队，不因 autoAck 吞掉异常。
                if (!ack.isAcknowledged()) {
                    ack.nack(true);
                }
            }
        };
    }

    /**
     * 解析事件方法参数
     *
     * @param method  监听方法
     * @param message 队列消息
     * @param event   反序列化后的应用事件
     * @param ack     消息确认句柄
     * @return 按监听方法参数顺序装配的实参数组
     */
    private Object[] resolveEventArguments(Method method, Message message,
                                          ApplicationEvent event, Acknowledgment ack) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        Object[] args = new Object[parameterTypes.length];

        for (int i = 0; i < parameterTypes.length; i++) {
            Class<?> paramType = parameterTypes[i];

            if (Acknowledgment.class.isAssignableFrom(paramType)) {
                args[i] = ack;
            } else if (Message.class.isAssignableFrom(paramType)) {
                args[i] = message;
            } else if (ApplicationEvent.class.isAssignableFrom(paramType)) {
                args[i] = event;
            } else {
                // 尝试反序列化为参数类型
                args[i] = message.getPayload(paramType);
            }
        }

        return args;
    }
}
