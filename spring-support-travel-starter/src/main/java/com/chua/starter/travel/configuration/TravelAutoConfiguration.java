package com.chua.starter.travel.configuration;

import com.chua.common.support.lang.datasource.engine.ShardKey;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.task.clean.CleanFlow;
import com.chua.common.support.task.clean.CleanPolicy;
import com.chua.starter.travel.controller.DeltaCompatController;
import com.chua.starter.travel.controller.TravelCaptureController;
import com.chua.starter.travel.controller.TravelController;
import com.chua.starter.travel.guard.TravelAccessGuard;
import com.chua.starter.travel.service.TravelCaptureService;
import com.chua.travel.clean.TravelCleanProvider;
import com.chua.travel.engine.FileTimeRawEngine;
import com.chua.travel.engine.JdbcTimeRawEngine;
import com.chua.travel.engine.MemoryTimeRawEngine;
import com.chua.travel.spi.TimeRawEngine;
import com.chua.travel.spi.UrlConfigurableEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 时间回溯装配：{@code plugin.travel.enabled=true}（缺省开启）时生效。
 *
 * <p>按 {@code plugin.travel.engine}（默认 jdbc）装配引擎：JDBC 由宿主 DataSource 注入，
 * memory/file 无数据源也可用，其它实现按 SPI 名取用并经 {@code plugin.travel.url} 接线；
 * 再按配置组装 {@link CleanFlow}（策略与备份保留口径一致，触发器可配多个），
 * 注册 {@code /v2/travel/**}、{@code /v2/delta-history/**} 兼容端点与捕获端点。
 * 显式配置 jdbc 但宿主没有 DataSource 时启动失败并给出可读原因，不静默降级。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@AutoConfiguration
@AutoConfigureAfter(name = {
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.JndiDataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.XADataSourceAutoConfiguration"
})
@ConditionalOnProperty(name = "plugin.travel.enabled", havingValue = "true", matchIfMissing = true)
public class TravelAutoConfiguration {

    /**
     * 日志。
     */
    private static final Logger log = LoggerFactory.getLogger(TravelAutoConfiguration.class);

    /**
     * 时间回溯引擎：按 {@code plugin.travel.engine} 选择实现。
     *
     * <ul>
     *   <li>{@code jdbc}（默认）：注入唯一 {@link DataSource}，分片表由引擎自建；</li>
     *   <li>{@code memory}：进程内存储，重启即丢（测试/本地）；</li>
     *   <li>{@code file}：落盘到 {@code plugin.travel.file-dir}（默认 {@code ${user.home}/travel-events}）；</li>
     *   <li>其它名称：按 SPI 名取实现，需连接的实现由 {@code plugin.travel.url} 注入。</li>
     * </ul>
     *
     * @param dataSourceProvider 宿主数据源（jdbc 模式必需）
     * @param environment        环境
     * @return 引擎
     */
    @Bean
    @ConditionalOnMissingBean(TimeRawEngine.class)
    public TimeRawEngine travelTimeRawEngine(ObjectProvider<DataSource> dataSourceProvider, Environment environment) {
        String name = environment.getProperty("plugin.travel.engine", "jdbc").trim().toLowerCase(java.util.Locale.ROOT);
        String keyName = environment.getProperty("plugin.travel.shard-key", "DAY");
        long shardSize = environment.getProperty("plugin.travel.shard-size", Long.class, 100_000L);
        TimeRawEngine engine;
        switch (name) {
            case "memory" -> engine = new MemoryTimeRawEngine().withShardKey(ShardKey.of(keyName));
            case "file" -> engine = new FileTimeRawEngine()
                    .withDirectory(environment.getProperty("plugin.travel.file-dir",
                            System.getProperty("user.home") + java.io.File.separator + "travel-events"))
                    .withShardKey(ShardKey.of(keyName));
            case "jdbc" -> {
                DataSource dataSource = dataSourceProvider.getIfAvailable();
                if (dataSource == null) {
                    throw new IllegalStateException("plugin.travel.engine=jdbc 需要宿主提供唯一 DataSource；"
                            + "无数据源时请改用 memory / file，或装配对应存储实现");
                }
                JdbcTimeRawEngine jdbc = new JdbcTimeRawEngine().withDataSource(dataSource);
                jdbc.withShardKey(ShardKey.of(keyName), shardSize);
                engine = jdbc;
            }
            default -> {
                TimeRawEngine found = ServiceProvider.of(TimeRawEngine.class).getNewExtension(name);
                if (found == null) {
                    throw new IllegalStateException("未找到时间回溯引擎实现: " + name
                            + "（可用 jdbc/memory/file，或装配对应存储模块）");
                }
                String url = environment.getProperty("plugin.travel.url", "");
                if (found instanceof UrlConfigurableEngine configurable && !url.isBlank()) {
                    configurable.withUrl(url);
                }
                engine = found;
            }
        }
        log.info("[travel] 已装配时间回溯引擎（engine={}，分片={}）", engine.engine(), engine.shardKey());
        return engine;
    }

    /**
     * 清理编排器：策略 {@code retention-days} / {@code max-count}，触发器
     * {@code plugin.travel.clean.triggers}（逗号分隔，默认 {@code scheduled}）。
     *
     * @param engine      时间回溯引擎
     * @param environment 环境
     * @return 编排器（销毁时停止触发器）
     */
    @Bean(destroyMethod = "stop")
    @ConditionalOnMissingBean(CleanFlow.class)
    public CleanFlow travelCleanFlow(TimeRawEngine engine, Environment environment) {
        Integer retentionDays = environment.getProperty("plugin.travel.clean.retention-days", Integer.class);
        Integer maxCount = environment.getProperty("plugin.travel.clean.max-count", Integer.class);
        int limit = environment.getProperty("plugin.travel.clean.limit", Integer.class, 1_000);
        CleanPolicy policy = new CleanPolicy(retentionDays, maxCount, null, Map.of());
        CleanFlow flow = CleanFlow.create(policy, limit).register(new TravelCleanProvider(engine));
        String triggers = environment.getProperty("plugin.travel.clean.triggers", "scheduled");
        long interval = environment.getProperty("plugin.travel.clean.interval-ms", Long.class, 3_600_000L);
        Map<String, String> options = new LinkedHashMap<>();
        if (triggers != null) {
            for (String name : triggers.split(",")) {
                String trimmed = name.trim();
                if (!trimmed.isEmpty()) {
                    options.put(trimmed, "interval-ms=" + interval);
                }
            }
        }
        if (!options.isEmpty()) {
            flow.startTriggers(options);
            log.info("[travel] 清理触发器已启动: {}", flow.startedTriggers());
        }
        return flow;
    }

    /**
     * 回溯端点：引擎已装配时注册。
     *
     * @param engine 引擎
     * @param flow   清理编排器
     * @return 控制器
     */
    @Bean
    @ConditionalOnMissingBean(TravelController.class)
    public TravelController travelController(TimeRawEngine engine, CleanFlow flow) {
        return new TravelController(engine, flow);
    }

    /**
     * 旧 {@code /v2/delta-history/**} 兼容端点：数据湖历史页仍在使用，读同一批
     * {@code kind=datalake-event} 记录并按旧响应形状输出。
     *
     * <p>宿主同时保留旧的 {@code spring-support-delta-lake-starter}（独立
     * {@code dl_history_event_*} 存储、同样映射 {@code /v2/delta-history/**}）时，
     * 配置 {@code plugin.travel.delta-compat.enabled=false} 可关闭本兼容控制器，
     * 避免两个控制器映射同一路径导致启动失败；默认开启。</p>
     *
     * @param engine 时间回溯引擎
     * @return 兼容控制器
     */
    @Bean
    @ConditionalOnMissingBean(DeltaCompatController.class)
    @ConditionalOnProperty(name = "plugin.travel.delta-compat.enabled", havingValue = "true", matchIfMissing = true)
    public DeltaCompatController deltaCompatController(TimeRawEngine engine) {
        return new DeltaCompatController(engine);
    }

    /**
     * 捕获编排：启动/停止变更捕获，记录写入同一引擎。
     *
     * @param engine 时间回溯引擎
     * @return 编排服务（销毁时停止全部捕获）
     */
    @Bean(destroyMethod = "stopAll")
    @ConditionalOnMissingBean(TravelCaptureService.class)
    public TravelCaptureService travelCaptureService(TimeRawEngine engine,
                                                     ObjectProvider<DataSource> dataSourceProvider) {
        return new TravelCaptureService(engine, dataSourceProvider.getIfAvailable());
    }

    /**
     * 捕获端点。
     *
     * @param service 捕获编排
     * @return 控制器
     */
    @Bean
    @ConditionalOnMissingBean(TravelCaptureController.class)
    public TravelCaptureController travelCaptureController(TravelCaptureService service) {
        return new TravelCaptureController(service);
    }

    /**
     * 写端点准入：清理与捕获启停要求令牌或本机/私网来源（只拦非 GET/HEAD/OPTIONS）。
     *
     * @param environment 环境（读令牌与私网开关）
     * @return MVC 配置
     */
    @Bean
    @ConditionalOnMissingBean(name = "travelAccessWebMvcConfigurer")
    public org.springframework.web.servlet.config.annotation.WebMvcConfigurer travelAccessWebMvcConfigurer(
            Environment environment) {
        String token = environment.getProperty("plugin.travel.access-token", "");
        boolean allowPrivate = environment.getProperty("plugin.travel.allow-private-network", Boolean.class, true);
        TravelAccessGuard guard = new TravelAccessGuard(token, allowPrivate);
        return new org.springframework.web.servlet.config.annotation.WebMvcConfigurer() {
            @Override
            public void addInterceptors(
                    org.springframework.web.servlet.config.annotation.InterceptorRegistry registry) {
                registry.addInterceptor(new com.chua.starter.travel.guard.TravelAccessInterceptor(guard))
                        .addPathPatterns("/v2/travel/clean", "/v2/travel/captures/**");
            }
        };
    }
}
