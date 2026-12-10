package com.chua.starter.asynctask.support;

import com.chua.asynctask.DefaultTaskEngine;
import com.chua.asynctask.TaskEngine;
import com.chua.asynctask.TaskEngineSetting;
import com.chua.asynctask.annotation.AsyncTaskHandler;
import com.chua.asynctask.spi.TaskHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.Map;

/**
 * 异步任务自动配置。
 *
 * <p>只装配一个 {@link TaskEngine}，把容器里的 {@code @AsyncTaskHandler} Bean 注册进去；
 * 事件桥、推送与管理接口由相邻配置类挂上来。宿主没配任何处理器也照常启动，
 * 引擎空转不占资源（虚拟线程按需创建）。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(AsyncTaskProperties.class)
@ConditionalOnProperty(prefix = AsyncTaskProperties.PRE, name = "enabled", havingValue = "true", matchIfMissing = true)
public class AsyncTaskAutoConfiguration {

    /**
     * 任务引擎。
     *
     * @param properties 配置
     * @param context    应用上下文
     * @param extra      运行期额外注册的处理器（如 job 适配器）
     * @return 引擎
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean(TaskEngine.class)
    public TaskEngine taskEngine(AsyncTaskProperties properties, ApplicationContext context,
                                 ObjectProvider<TaskHandler> extra,
                                 ObjectProvider<com.chua.asynctask.store.TaskStore> storeProvider) {
        TaskEngineSetting setting = new TaskEngineSetting()
                .nodeId(resolveNodeId(properties, context))
                .maxRunning(properties.getMaxRunning())
                .queueCapacity(properties.getQueueCapacity())
                .retainCompleted(properties.getRetainCompleted());
        if (properties.getDefaultTimeoutMs() > 0) {
            setting.defaultTimeout(Duration.ofMillis(properties.getDefaultTimeoutMs()));
        }
        DefaultTaskEngine engine = new DefaultTaskEngine(setting);
        com.chua.asynctask.store.TaskStore store = resolveStore(storeProvider);
        if (store != null) {
            engine.setStore(store);
        }
        registerAnnotated(engine, context);
        extra.stream().forEach(handler -> {
            try {
                engine.register(handler);
            } catch (IllegalStateException duplicated) {
                throw new IllegalStateException("异步任务处理器名冲突: " + handler.name()
                        + "（@AsyncTaskHandler 与运行期注册重名）", duplicated);
            }
        });
        return engine;
    }

    /**
     * 解析台账：装配失败（如宿主有 MyBatis 但没有数据源）时回落内存并告警，
     * 不让「可选持久化」把整个引擎拖成启动失败。
     *
     * @param storeProvider 台账提供者
     * @return 台账，不可用时为 null
     */
    private static com.chua.asynctask.store.TaskStore resolveStore(
            ObjectProvider<com.chua.asynctask.store.TaskStore> storeProvider) {
        try {
            return storeProvider.getIfAvailable();
        } catch (Throwable error) {
            log.warn("[asynctask] 台账不可用，回落内存记录 cause={}", error.getMessage());
            return null;
        }
    }

    /**
     * 收集标注 {@link AsyncTaskHandler} 的 Bean 并注册。
     *
     * @param engine  引擎
     * @param context 应用上下文
     */
    private void registerAnnotated(TaskEngine engine, ApplicationContext context) {
        Map<String, Object> beans = context.getBeansWithAnnotation(AsyncTaskHandler.class);
        for (Object bean : beans.values()) {
            if (!(bean instanceof TaskHandler handler)) {
                continue;
            }
            AsyncTaskHandler meta = bean.getClass().getAnnotation(AsyncTaskHandler.class);
            String name = meta != null && !meta.value().isBlank() ? meta.value() : handler.name();
            engine.register(new NamedTaskHandler(name, handler));
        }
    }

    /**
     * 解析节点标识：显式配置优先，否则按应用名推导。
     *
     * @param properties 配置
     * @param context    应用上下文
     * @return 标识
     */
    private static String resolveNodeId(AsyncTaskProperties properties, ApplicationContext context) {
        if (properties.getNodeId() != null && !properties.getNodeId().isBlank()) {
            return properties.getNodeId();
        }
        String applicationName = context.getEnvironment().getProperty("spring.application.name");
        return applicationName == null || applicationName.isBlank() ? "local" : applicationName;
    }
}
