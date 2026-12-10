package com.chua.starter.asynctask.support;

import com.chua.asynctask.TaskEngine;
import com.chua.socket.support.session.SocketSessionTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 任务事件桥装配：引擎事件 → Spring 事件 + Socket 广播。
 *
 * @since 4.0.0.51
 * @author CH
 */
@Configuration
@ConditionalOnClass(TaskEngine.class)
public class AsyncTaskBridgeConfiguration {

    /**
     * 事件桥。
     *
     * @param engine         任务引擎
     * @param publisher      Spring 事件发布器
     * @param socketTemplate Socket 会话模板提供者
     * @param properties     配置
     * @return 事件桥
     */
    @Bean
    public AsyncTaskEventBridge asyncTaskEventBridge(TaskEngine engine,
                                                     ApplicationEventPublisher publisher,
                                                     ObjectProvider<SocketSessionTemplate> socketTemplate,
                                                     AsyncTaskProperties properties) {
        AsyncTaskEventBridge bridge = new AsyncTaskEventBridge(publisher, socketTemplate, properties);
        bridge.bind(engine);
        return bridge;
    }
}
