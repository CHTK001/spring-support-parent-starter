package com.chua.starter.travel.configuration;

import com.chua.common.support.lang.datasource.engine.ShardKey;
import com.chua.common.support.task.clean.CleanFlow;
import com.chua.common.support.task.clean.CleanPolicy;
import com.chua.starter.travel.controller.DeltaCompatController;
import com.chua.starter.travel.controller.TravelCaptureController;
import com.chua.starter.travel.controller.TravelController;
import com.chua.starter.travel.service.TravelCaptureService;
import com.chua.travel.clean.TravelCleanProvider;
import com.chua.travel.engine.JdbcTimeRawEngine;
import com.chua.travel.spi.TimeRawEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 时间回溯装配：宿主有唯一数据源且 {@code plugin.travel.enabled=true}（缺省开启）时生效。
 *
 * <p>只做三件事：把宿主 {@link DataSource} 注入 {@link JdbcTimeRawEngine}；按配置组装
 * {@link CleanFlow}（策略与备份保留口径一致，触发器可配多个）；注册 {@code /v2/travel/**}
 * 控制器。无数据源时整体不装配，端点返回 404，不伪造数据。</p>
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
     * 时间回溯引擎：分片粒度读 {@code plugin.travel.shard-key}（默认 DAY）与
     * {@code plugin.travel.shard-size}（数值分片每片上限，默认 100000）。
     *
     * @param dataSource  宿主数据源
     * @param environment 环境
     * @return 引擎
     */
    @Bean
    @ConditionalOnMissingBean(TimeRawEngine.class)
    @ConditionalOnSingleCandidate(DataSource.class)
    public TimeRawEngine travelTimeRawEngine(DataSource dataSource, Environment environment) {
        String keyName = environment.getProperty("plugin.travel.shard-key", "DAY");
        long shardSize = environment.getProperty("plugin.travel.shard-size", Long.class, 100_000L);
        JdbcTimeRawEngine engine = new JdbcTimeRawEngine().withDataSource(dataSource);
        engine.withShardKey(ShardKey.of(keyName), shardSize);
        log.info("[travel] 已装配时间回溯引擎（分片={}，数值每片={}）", engine.shardKey(), shardSize);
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
     * @param engine 时间回溯引擎
     * @return 兼容控制器
     */
    @Bean
    @ConditionalOnMissingBean(DeltaCompatController.class)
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
    public TravelCaptureService travelCaptureService(TimeRawEngine engine) {
        return new TravelCaptureService(engine);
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
}
