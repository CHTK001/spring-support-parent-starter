package com.chua.socket.support.bridge;

import com.chua.common.support.lang.json.Json;
import com.chua.socket.support.session.SocketSessionTemplate;
import com.chua.starter.common.support.api.policy.PolicyChangeEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 策略变更事件 → Socket 广播桥。
 *
 * <p>监听 {@link PolicyChangeEvent}（由 {@code spring-support-common-starter} 的策略中心发布），
 * 把「谁改了哪个模块的哪个键、是否已生效、是否需要重启」广播到全局 socket 连接。
 * 事件契约在 common，桥接实现在 socket-starter：策略中心不依赖 socket，
 * 宿主未启用 socket 时本类只打 debug 日志、不影响保存链路。</p>
 *
 * <p>载荷对齐前端 {@code WsMessage}：{@code {module, event, data, dataId, timestamp}}，
 * 前端 {@code socket.subscribe("policy", "change", handler)} 即可收到，
 * 台账与审计区据此自动刷新，不必手点「刷新」。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SocketPolicyChangeBridge {

    /**
     * 前端全局 socket 监听的传输事件名。
     */
    private static final String TRANSPORT_EVENT = "message";

    /**
     * 前端订阅用的模块标识。
     */
    public static final String MODULE = "policy";

    /**
     * 前端订阅用的事件名。
     */
    public static final String EVENT = "change";

    /**
     * Socket 会话模板提供者（延迟解析，socket 未启用时为空）。
     */
    private final ObjectProvider<SocketSessionTemplate> templateProvider;

    /**
     * 监听策略变更事件并广播到全局 socket 连接。
     *
     * @param event 策略变更事件
     */
    @EventListener
    public void onPolicyChangeEvent(PolicyChangeEvent event) {
        if (event == null) {
            return;
        }
        SocketSessionTemplate template = templateProvider.getIfAvailable();
        if (template == null) {
            log.debug("[socket-bridge] Socket 未启用，跳过策略变更广播: {}.{} {}", 
                    event.getModule(), event.getConfigKey(), event.getAction());
            return;
        }
        String payload;
        try {
            payload = Json.toJson(toMessage(event));
        } catch (Exception e) {
            log.warn("[socket-bridge] 策略变更序列化失败: {}.{}, reason={}",
                    event.getModule(), event.getConfigKey(), e.getMessage());
            return;
        }
        try {
            template.broadcast(TRANSPORT_EVENT, payload);
        } catch (Exception e) {
            // 推送是旁路：失败只降级，绝不能让策略保存因此失败
            log.debug("[socket-bridge] 策略变更广播失败: {}.{}, reason={}",
                    event.getModule(), event.getConfigKey(), e.getMessage());
        }
    }

    /**
     * 组装前端可消费的消息体。
     *
     * @param event 策略变更事件
     * @return 包含 module / event / data / dataId / timestamp 的消息映射
     */
    Map<String, Object> toMessage(PolicyChangeEvent event) {
        Map<String, Object> data = new LinkedHashMap<>(10);
        data.put("module", event.getModule());
        data.put("configKey", event.getConfigKey());
        data.put("action", event.getAction());
        data.put("valueSummary", event.getValueSummary());
        data.put("applied", event.isApplied());
        data.put("requiresRestart", event.isRequiresRestart());
        data.put("traceId", event.getTraceId());
        data.put("at", event.getAt() == null ? "" : event.getAt().toString());

        Map<String, Object> message = new LinkedHashMap<>(6);
        message.put("module", MODULE);
        message.put("event", EVENT);
        message.put("data", data);
        message.put("dataId", event.getModule());
        message.put("timestamp", System.currentTimeMillis());
        return message;
    }
}
