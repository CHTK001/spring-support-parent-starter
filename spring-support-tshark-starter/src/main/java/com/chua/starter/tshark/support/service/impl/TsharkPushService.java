package com.chua.starter.tshark.support.service.impl;

import com.chua.common.support.lang.json.Json;
import com.chua.socket.support.session.SocketSessionTemplate;
import com.chua.starter.tshark.support.runtime.TsharkInstallStreamRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 抓包专属的 Socket 与 SSE 事件发布。
 *
 * <p>保留既有 {@code monitor/tshark-packet}、{@code monitor/tshark-session}
 * 订阅契约；模块标识仅是线协议，不代表依赖监控业务。未选择 Socket 实现时，
 * 会话 SSE 仍独立发布，推送失败不影响抓包和持久化主流程。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TsharkPushService {

    /**
     * 部署宿主提供的实时传输契约。
     */
    private final ObjectProvider<SocketSessionTemplate> socketTemplateProvider;

    /**
     * 本模块会话事件流。
     */
    private final TsharkInstallStreamRegistry streamRegistry;

    /**
     * 发布报文事件。
     *
     * @param payload 报文数据
     * @param sessionId 会话标识，可为空
     */
    public void pushTsharkPacket(Serializable payload, Long sessionId) {
        broadcast("tshark-packet", payload, sessionId);
    }

    /**
     * 发布会话状态变更，同时保持 SSE 与 Socket 两条通道独立。
     *
     * @param payload 会话数据
     * @param sessionId 会话标识，可为空
     */
    public void pushTsharkSession(Serializable payload, Long sessionId) {
        broadcast("tshark-session", payload, sessionId);
        broadcastSession(payload);
    }

    /**
     * 发布会话删除结果。
     *
     * @param sessionId 已删除的会话标识
     */
    public void pushTsharkSessionDeleted(Long sessionId) {
        Map<String, Object> payload = new LinkedHashMap<>(2);
        payload.put("id", sessionId);
        payload.put("deleted", true);
        broadcast("tshark-session", payload, sessionId);
        broadcastSession(payload);
    }

    /**
     * 按既有消息包格式向前端订阅者广播。
     *
     * @param event 事件名称
     * @param data 事件载荷
     * @param sessionId 会话标识，可为空
     */
    private void broadcast(String event, Object data, Long sessionId) {
        try {
            SocketSessionTemplate template = socketTemplateProvider.getIfAvailable();
            if (template == null) {
                return;
            }
            Map<String, Object> envelope = new LinkedHashMap<>(5);
            envelope.put("module", "monitor");
            envelope.put("event", event);
            envelope.put("data", data);
            if (sessionId != null) {
                envelope.put("dataId", String.valueOf(sessionId));
            }
            envelope.put("timestamp", System.currentTimeMillis());
            template.broadcast("message", Json.toJson(envelope));
        } catch (Exception exception) {
            log.debug("[tshark] Socket 事件发布跳过 event={} reason={}", event, exception.getMessage());
        }
    }

    /**
     * 向抓包全局事件流发布会话变化。
     *
     * @param payload 会话数据或删除标记
     */
    private void broadcastSession(Object payload) {
        try {
            streamRegistry.broadcastSession(payload);
        } catch (Exception exception) {
            log.debug("[tshark] 会话 SSE 发布跳过: {}", exception.getMessage());
        }
    }
}
