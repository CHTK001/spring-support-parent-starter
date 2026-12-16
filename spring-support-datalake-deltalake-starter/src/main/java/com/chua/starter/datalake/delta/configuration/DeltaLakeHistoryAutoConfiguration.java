package com.chua.starter.datalake.delta.configuration;

import com.chua.common.support.lang.datasource.engine.ShardKey;
import com.chua.datalake.support.history.JdbcDeltaHistoryStore;
import com.chua.datalake.support.sink.HistorySink;
import com.chua.datalake.support.spi.history.DeltaHistoryStore;
import com.chua.starter.datalake.delta.controller.DeltaHistoryController;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;

/**
 * deltaLake 历史装配：宿主有数据源且 {@code datalake.enabled=true} 时生效。
 *
 * <p>只做装配一件事：把宿主 {@link DataSource} 注入 {@link JdbcDeltaHistoryStore}，
 * 并把存储接进数据湖服务端已注册的 {@code HistorySink}（服务端由
 * {@code DatalakeManageAutoConfiguration} 装配，本配置只补接线）；无数据源或
 * 未启用 datalake 时整体不装配，前端据 404 呈现未启用空态。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Slf4j
@AutoConfiguration
@AutoConfigureAfter(name = {
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.JndiDataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.XADataSourceAutoConfiguration",
        "com.chua.starter.datalake.configuration.DatalakeManageAutoConfiguration"
})
public class DeltaLakeHistoryAutoConfiguration {

    /**
     * 历史存储 Bean：分片粒度读配置 {@code datalake.history.shard-key}（默认 DAY）与
     * {@code datalake.history.number-shard-size}（数值分片每片上限，默认 100000）。
     *
     * @param dataSource 宿主数据源
     * @param environment 环境（读分片配置）
     * @return 历史存储
     */
    @Bean
    @ConditionalOnMissingBean(DeltaHistoryStore.class)
    @ConditionalOnSingleCandidate(DataSource.class)
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public DeltaHistoryStore deltaHistoryStore(DataSource dataSource, Environment environment) {
        String keyName = environment.getProperty("datalake.history.shard-key", "DAY");
        long numberSize = environment.getProperty("datalake.history.number-shard-size", Long.class, 100000L);
        JdbcDeltaHistoryStore store = new JdbcDeltaHistoryStore().withDataSource(dataSource);
        store.withShardKey(ShardKey.of(keyName), numberSize);
        log.info("[delta-history] 已装配历史存储（分片={}，数值每片={}）", store.shardKey(), numberSize);
        return store;
    }

    /**
     * 把存储接进数据湖服务端已注册的 {@code HistorySink}。
     *
     * <p>Sink 由 SPI 创建、服务端构建后登记在本配置之前不可见，故这里以 Bean
     * 后处理器方式在服务端 Bean 就绪时统一接线：扫描已注册 Sink 中的
     * {@link HistorySink} 注入存储。服务端由 {@code DatalakeManageAutoConfiguration}
     * 装配，其 {@code wireJdbcSinkDataSource} 同口径处理 JdbcSink。</p>
     *
     * @param storeProvider 历史存储（可选，未装配时不接线）
     * @param serverProvider 数据湖服务端（可选）
     * @return 接线动作 Bean（容器周期内执行一次）
     */
    @Bean
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public DeltaHistorySinkWiring deltaHistorySinkWiring(ObjectProvider<DeltaHistoryStore> storeProvider,
                                                          ObjectProvider<com.chua.datalake.support.server.DatalakeServer> serverProvider) {
        DeltaHistoryStore store = storeProvider.getIfAvailable();
        com.chua.datalake.support.server.DatalakeServer server = serverProvider.getIfAvailable();
        if (store != null && server != null) {
            int wired = 0;
            for (var sink : server.getSinkManager().allSinks()) {
                if (sink instanceof HistorySink historySink) {
                    historySink.withStore(store);
                    wired++;
                }
            }
            if (wired > 0) {
                log.info("[delta-history] 已为 {} 个 HistorySink 注入历史存储", wired);
            }
        }
        return new DeltaHistorySinkWiring();
    }

    /**
     * 接线完成后置对象（仅占位，避免零 Bean 警告；接线已在工厂方法内完成）。
     */
    public static final class DeltaHistorySinkWiring {
    }

    /**
     * 历史/时间旅行端点：{@code datalake.enabled=true} 且存储已装配时生效。
     *
     * @param store 历史存储
     * @return 控制器
     */
    @Bean
    @ConditionalOnMissingBean(DeltaHistoryController.class)
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public DeltaHistoryController deltaHistoryController(DeltaHistoryStore store) {
        return new DeltaHistoryController(store);
    }
}
