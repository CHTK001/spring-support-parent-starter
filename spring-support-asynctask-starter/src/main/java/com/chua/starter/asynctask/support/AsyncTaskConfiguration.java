package com.chua.starter.asynctask.support;

import com.chua.asynctask.spi.TaskHandler;
import com.chua.asynctask.spi.TaskListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.chua.asynctask.TaskEngine;
import com.chua.starter.asynctask.support.lazy.LazyTaskController;
import com.chua.starter.asynctask.support.lazy.LazyTaskService;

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
    /**
     * 异步任务查询控制器（任务快照 / 统计 / 处理器指标 / 取消）。
     *
     * <p>控制器是 {@code @RestController}，不在宿主扫描包内，必须在此显式注册，
     * 否则 {@code /v2/asynctask/**} 整体 404。</p>
     *
     * @param engine 任务引擎
     * @return 查询控制器
     */
    @Bean
    @ConditionalOnMissingBean
    public AsyncTaskController asyncTaskController(TaskEngine engine) {
        return new AsyncTaskController(engine);
    }

    /**
     * Lazy 聚合任务内存注册表与业务服务（任务中心 /v2/task/lazy/** 使用）。
     *
     * @return Lazy 任务服务
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public LazyTaskService lazyTaskService() {
        return new LazyTaskService();
    }

    /**
     * Lazy 聚合任务 REST 控制器；不在宿主扫描包内，必须在此显式注册。
     *
     * @param lazyTaskService Lazy 任务服务
     * @return Lazy 控制器
     */
    @Bean
    @ConditionalOnMissingBean
    public LazyTaskController lazyTaskController(LazyTaskService lazyTaskService) {
        return new LazyTaskController(lazyTaskService);
    }

    /**
     * 异步任务 SSE 端点（受 {@code plugin.asynctask.push.sse} 门控）。
     *
     * @param engine 任务引擎
     * @return SSE 控制器
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnClass(name = "org.springframework.web.servlet.mvc.method.annotation.SseEmitter")
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnProperty(prefix = AsyncTaskProperties.PRE, name = "push.sse", havingValue = "true", matchIfMissing = true)
    public AsyncTaskSseController asyncTaskSseController(TaskEngine engine) {
        return new AsyncTaskSseController(engine);
    }

    /**
     * 收集并注册 {@link TaskListener} 监听器到引擎。
     *
     * @param engine   引擎
     * @param listeners 监听器提供方
     * @return 门面绑定器（持有即完成注册）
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
