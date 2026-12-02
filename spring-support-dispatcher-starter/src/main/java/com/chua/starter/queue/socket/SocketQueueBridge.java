package com.chua.starter.queue.socket;

import com.chua.common.support.concurrent.dispatcher.message.Acknowledgment;
import com.chua.common.support.concurrent.dispatcher.message.Message;
import com.chua.common.support.concurrent.dispatcher.message.MessageQueueTemplate;
import com.chua.socket.support.session.SocketSessionTemplate;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 队列 → Socket 桥接监听器
 * <p>
 * 监听固定 topic {@code socket:push}（业务方统一向此 topic 发送），
 * 从消息 payload 解析 {@code {module, event, data, dataId}} 后，
 * 通过 {@link SocketSessionTemplate} 广播到前端。
 * 业务模块（如监控）无需直接依赖 Socket，只向 队列 发消息即可。
 * </p>
 *
 * <h3>协议</h3>
 * <pre>
 * topic:   socket:push
 * payload: { "module":"monitor", "event":"alarm", "data":{...}, "dataId": "..." }
 * 广播格式对齐前端 WsMessage（socket.io "message" 事件，载荷含 module/event/data），
 * 前端 socket.subscribe(module, event) 按 module_event 分发。
 * </pre>
 *
 * @author CH
 * @since 4.0.0.42
 */
@Slf4j
@RequiredArgsConstructor
public class SocketQueueBridge {

    /**
     * 固定订阅 topic：业务方统一向此 topic 发送 Socket 广播消息
     */
    public static final String TOPIC = "socket:push";

    /**
     * Socket 会话模板（Socket 未启用时为空实现）
     */
    private final ObjectProvider<SocketSessionTemplate> socketTemplateProvider;

    /**
     * JSON 解析器
     */
    private final ObjectMapper objectMapper;

    /** 消息队列模板；未启用队列时不建立订阅。 */
    private final MessageQueueTemplate messageTemplate;

    /** 载荷协议由消费方选择，订阅和消息确认始终由本扩展负责。 */
    private final PayloadMode payloadMode;

    /** 既有两类生产者的载荷协议。 */
    public enum PayloadMode {
        /** 通用消息补齐时间戳，非对象载荷封装为 system/message。 */
        ENVELOPE,
        /** 生产者已封装协议，非空载荷按原文发送。 */
        PASSTHROUGH
    }

    /**
     * 直接订阅模板，避免依赖宿主是否启用了注解监听器处理器。
     * 订阅资源随 MessageQueueTemplate 关闭，不取消其他消费者的同主题订阅。
     */
    @PostConstruct
    public void init() {
        if (messageTemplate != null) {
            if (payloadMode == PayloadMode.ENVELOPE) {
                messageTemplate.subscribe(TOPIC, this::handleMessage, true, 1);
            } else {
                messageTemplate.subscribe(TOPIC, this::handleMessage);
            }
        }
    }

    /**
     * 按既有协议转发消息；空载荷、缺 Socket 模板和广播失败均确认消费。
     *
     * @param message 队列消息
     * @param ack 消费确认句柄
     */
    private void handleMessage(Message message, Acknowledgment ack) {
        try {
            if (message == null) {
                return;
            }
            if (payloadMode == PayloadMode.ENVELOPE) {
                onSocketMessage(message);
                return;
            }
            String payload = message.getPayloadAsString();
            if (payload == null || payload.isBlank()) {
                return;
            }
            SocketSessionTemplate template = socketTemplateProvider.getIfAvailable();
            if (template != null) {
                template.broadcast("message", payload);
            }
        } catch (Exception e) {
            log.warn("[socket-bridge] 广播失败: {}", e.getMessage());
        } finally {
            if (ack != null) {
                ack.acknowledge();
            }
        }
    }

    /**
     * 监听 Socket:push topic，解析 payload 后广播到所有前端会话
     *
     * @param message 队列消息（payload 为 JSON 字符串）
     */
    public void onSocketMessage(Message message) {
        SocketSessionTemplate template = socketTemplateProvider.getIfAvailable();
        if (template == null) {
            log.debug("[socket-bridge] Socket 未启用，跳过广播 topic={}", message.getDestination());
            return;
        }
        try {
            Map<String, Object> dataMap = parsePayload(message.getPayloadAsString());
            if (dataMap == null) {
                dataMap = new LinkedHashMap<>(3);
                dataMap.put("module", "system");
                dataMap.put("event", "message");
                dataMap.put("data", message.getPayloadAsString());
            }
            dataMap.putIfAbsent("timestamp", System.currentTimeMillis());
            String module = String.valueOf(dataMap.getOrDefault("module", "system"));
            String event = String.valueOf(dataMap.getOrDefault("event", "message"));
            template.broadcast("message", objectMapper.writeValueAsString(dataMap));
            log.debug("[socket-bridge] 广播 module={} event={}", module, event);
        } catch (Exception e) {
            log.warn("[socket-bridge] 广播失败 topic={}: {}", message.getDestination(), e.getMessage());
        }
    }

    /**
     * 解析消息载荷为 映射（兼容 JSON 对象）
     *
     * @param payload 载荷字符串
     * @return Map 或 空（载荷为空或非法 JSON 时）
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parsePayload(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        try {
            Object parsed = objectMapper.readValue(payload, Object.class);
            return parsed instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
        } catch (Exception e) {
            log.debug("[socket-bridge] payload 非 JSON 对象，原样透传: {}", e.getMessage());
            return null;
        }
    }
}
