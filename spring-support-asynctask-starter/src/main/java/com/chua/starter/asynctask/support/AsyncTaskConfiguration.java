package com.chua.starter.asynctask.support;

import com.chua.asynctask.spi.TaskHandler;
import com.chua.asynctask.spi.TaskListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.chua.asynctask.TaskEngine;

/**
 * 异步任务自动配置入口（聚合）。
 *
 * @since 4.0.0.51
 * @author CH
 */
@Configuration
@AutoConfigureAfter(AsyncTaskAutoConfiguration.class)
public class AsyncTaskConfiguration {

    /**
     * 收集容器里的 {@link TaskListener} 并挂到引擎。
     *
     * @param engine    任务引擎
     * @param listeners 监听器提供者
     * @return 桥接器（无实际职责，仅保序）
     */
    @Bean
    public AsyncTaskListenerBinder asyncTaskListenerBinder(TaskEngine engine,
                                                            ObjectProvider<TaskListener> listeners) {
        AsyncTaskListenerBinder binder = new AsyncTaskListenerBinder(engine);
        listeners.orderedStream().forEach(binder::add);
        return binder;
    }

    /**
     * 启动恢复：RUNNING 收口为 FAILED，QUEUED 重新入队。
     *
     * @param engine        任务引擎
     * @param storeProvider 台账提供者
     * @return 恢复器
     */
    @Bean
    public AsyncTaskRecoveryRunner asyncTaskRecoveryRunner(TaskEngine engine,
                                                           ObjectProvider<com.chua.asynctask.store.TaskStore> storeProvider) {
        return new AsyncTaskRecoveryRunner(engine, storeProvider);
    }

    /**
     * 监听器挂载器。
     *
     * @since 4.0.0.51
     * @author CH
     */
    static class AsyncTaskListenerBinder {

        /**
         * 任务引擎
         */
        private final TaskEngine engine;

        /**
         * 构造。
         *
         * @param engine 任务引擎
         */
        AsyncTaskListenerBinder(TaskEngine engine) {
            this.engine = engine;
        }

        /**
         * 挂载监听器。
         *
         * @param listener 监听器
         */
        void add(TaskListener listener) {
            engine.addListener(listener);
        }
    }
}
