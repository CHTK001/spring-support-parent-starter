package com.chua.starter.asynctask.support;

import com.chua.asynctask.event.TaskEvent;
import com.chua.asynctask.spi.TaskListener;
import com.chua.socket.support.MsgEvent;
import com.chua.socket.support.session.SocketSessionTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 任务事件桥：引擎事件 → Spring 事件 + Socket 广播。
 *
 * <p>Socket 走 {@code ObjectProvider} 延迟取用——宿主没装任何 {@link SocketSessionTemplate}
 * 实现时静默跳过，轮询与 REST 查询不受影响。广播 + 前端按 {@code taskId} 过滤，
 * 不做 userId→sessionId 定向（模块不持有会话归属映射）。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@Slf4j
public class AsyncTaskEventBridge implements TaskListener {

    /**
     * Spring 事件发布器
     */
    private final ApplicationEventPublisher publisher;

    /**
     * Socket 会话模板（可空）
     */
    private final ObjectProvider<SocketSessionTemplate> socketTemplate;

    /**
     * 配置
     */
    private final AsyncTaskProperties properties;

    /**
     * 构造。
     *
     * @param publisher      Spring 事件发布器
     * @param socketTemplate Socket 会话模板提供者
     * @param properties     配置
     */
    public AsyncTaskEventBridge(ApplicationEventPublisher publisher,
                                ObjectProvider<SocketSessionTemplate> socketTemplate,
                                AsyncTaskProperties properties) {
        this.publisher = publisher;
        this.socketTemplate = socketTemplate;
        this.properties = properties;
    }

    /**
     * 订阅引擎事件流，桥接到 Spring 事件与 Socket 广播。
     *
     * @param engine 引擎
     */
    public void bind(com.chua.asynctask.TaskEngine engine) {
        engine.events().subscribe(this::bridge);
    }

    /**
     * 桥接单个事件。
     *
     * @param event 任务事件
     */
    void bridge(TaskEvent event) {
        publisher.publishEvent(event);
        if (properties.getPush().isSocket()) {
            SocketSessionTemplate template = socketTemplate.getIfAvailable();
            if (template == null) {
                return;
            }
            try {
                MsgEvent msg = new MsgEvent();
                msg.setName(event.taskId());
                msg.setModule("asynctask");
                msg.setMsg(event.type().name());
                msg.setType(event.state() == null ? null : event.state().name());
                msg.setDataId(event.taskTraceId());
                msg.setStep(event.attempt());
                msg.setStatus(event.phase() == null ? "" : event.phase());
                msg.setData(event.message() == null ? "" : event.message());
                msg.setTimestamp(event.timestamp());
                template.sendObject(properties.getPush().getEvent(), msg);
            } catch (Throwable error) {
                log.debug("[asynctask] Socket 广播失败 cause={}", error.getMessage());
            }
        }
    }
}
