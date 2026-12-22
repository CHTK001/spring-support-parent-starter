package com.chua.starter.datalake.configuration;

import com.chua.common.support.ai.chat.ChatClient;
import com.chua.datalake.support.pipeline.JdbcPipelineManager;
import com.chua.datalake.support.lookup.ServiceLookup;
import com.chua.datalake.support.server.DatalakeServer;
import com.chua.datalake.support.server.DatalakeServerBuilder;
import com.chua.datalake.support.sink.JdbcSink;
import com.chua.travel.sink.TravelHistorySink;
import com.chua.travel.spi.TimeRawEngine;
import com.chua.datalake.support.spi.pipeline.PipelineManager;
import com.chua.datalake.support.spi.sink.DataSink;
import com.chua.starter.datalake.collector.HttpInboundCollector;
import com.chua.starter.datalake.controller.DatalakeManageController;
import com.chua.starter.datalake.service.DlServiceController;
import com.chua.starter.datalake.service.DlServiceRuntime;
import com.chua.starter.datalake.service.DlServiceStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;

import javax.sql.DataSource;

/**
 * 数据中台管理自动装配。
 *
 * <p>统一管理数据中台服务端与管理面的装配：</p>
 * <ol>
 *   <li>宿主存在 {@link DataSource} 且未自定义 {@link PipelineManager} 时，
 *       装配 {@link JdbcPipelineManager}（管线配置落库 + 编译缓存），使管线在重启后仍在；</li>
 *   <li>{@code datalake.enabled=true} 时构建并同步启动 {@link DatalakeServer}，
 *       容器关闭时停止服务端；</li>
 *   <li>数据中台启用时，
 *       暴露 {@code /v2/datalake/**} 管理端点。</li>
 * </ol>
 *
 * <p>控制器条件用 {@code @ConditionalOnProperty(datalake.enabled=true)}，而不用
 * {@code @ConditionalOnBean(DatalakeServer.class)}：后者跨自动装配类按「bean 定义
 * 是否已登记」判定，受解析/注册顺序影响，在本运行时（Spring Boot 4，2026-11-23
 * 194 实证）恒不命中——jdbcPipelineManager 正常装配、datalakeServer 也已创建，
 * 控制器却被静默跳过，{@code /v2/datalake/**} 整体 404。属性条件与 bean 注册顺序
 * 无关；服务端与控制器由本配置统一装配，不依赖 API 公共配置模块。
 * 数据源自动配置先于本配置解析，保证 JDBC 管线管理器能发现宿主的数据源。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@AutoConfiguration
@AutoConfigureAfter(name = {
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.JndiDataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.XADataSourceAutoConfiguration"
})
public class DatalakeManageAutoConfiguration {

    /**
     * JDBC 管线管理器：宿主有数据源且未自定义 PipelineManager 时生效。
     *
     * @param dataSource 宿主数据源
     * @return 可持久化的管线管理器
     */
    @Bean
    @ConditionalOnMissingBean(PipelineManager.class)
    @ConditionalOnSingleCandidate(DataSource.class)
    public PipelineManager jdbcPipelineManager(DataSource dataSource) {
        log.info("[datalake-manage] 装配 JdbcPipelineManager（管线配置落库 sys_datalake_pipeline）");
        return new JdbcPipelineManager(dataSource);
    }

    /**
     * 构建并同步启动数据中台；未提供管线管理器时沿用构建器的内存实现。
     *
     * <p>Sink 由 SPI 创建，`JdbcSink` 需要外部 `DataSource` 才能写入；宿主有数据源时
     * 在这里注入，避免 DSL 里无法表达 `DataSource` 对象导致 jdbc 目标永远写不进去。</p>
     *
     * @param pipelineManagerProvider 宿主自定义或本配置提供的管线管理器
     * @param serviceLookupProvider   采集器查找器
     * @param dataSourceProvider      宿主数据源（可选）
     * @return 已启动的数据中台服务端
     */
    @Bean(destroyMethod = "stop")
    @ConditionalOnMissingBean(DatalakeServer.class)
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public DatalakeServer datalakeServer(ObjectProvider<PipelineManager> pipelineManagerProvider,
                                         ObjectProvider<ServiceLookup> serviceLookupProvider,
                                         ObjectProvider<DataSource> dataSourceProvider,
                                         ObjectProvider<com.chua.common.support.ai.chat.DecisionsClient> decisionsProvider,
                                         org.springframework.core.env.Environment environment) {
        DatalakeServerBuilder builder = DatalakeServerBuilder.builder();
        PipelineManager pipelineManager = pipelineManagerProvider.getIfAvailable();
        if (pipelineManager != null) {
            builder.pipelineManager(pipelineManager);
            log.info("[datalake-manage] 已注入外部 PipelineManager: {}", pipelineManager.getClass().getSimpleName());
        }
        ServiceLookup lookup = serviceLookupProvider.getIfAvailable();
        if (lookup != null) {
            builder.serviceLookup(lookup);
        }
        String offsetPath = environment.getProperty("datalake.offset.base-path");
        if (offsetPath != null && !offsetPath.isBlank()) {
            builder.offsetBasePath(java.nio.file.Path.of(offsetPath.trim()));
            log.info("[datalake-manage] 索引（订阅位点）根目录: {}", offsetPath.trim());
        }
        com.chua.common.support.ai.chat.DecisionsClient decisionsClient = decisionsProvider.getIfAvailable();
        if (decisionsClient != null) {
            builder.decisionsClient(decisionsClient);
            log.info("[datalake-manage] 已注入编排决策客户端: {}", decisionsClient.getClass().getSimpleName());
        } else {
            log.info("[datalake-manage] 未装配决策客户端，编排决策段将 fail-closed（宿主需注册 DecisionsClient Bean 或装配 ai-starter）");
        }
        DatalakeServer server = builder.build();
        wireJdbcSinkDataSource(server, dataSourceProvider.getIfAvailable());
        log.info("[datalake-manage] 数据中台已构建，等待容器就绪后启动（SmartLifecycle）");
        return server;
    }

    /**
     * 给已注册的 {@code JdbcSink} 注入宿主数据源。
     *
     * <p>没有数据源时只告警不启动失败：其它 Sink（log/realtime/statistic）不需要它，
     * 而 jdbc 目标在写入时会以可读错误返回 false，不会被误认为成功。</p>
     *
     * @param server     数据中台
     * @param dataSource 宿主数据源，可为 null
     */
    private void wireJdbcSinkDataSource(DatalakeServer server, DataSource dataSource) {
        int wired = 0;
        for (DataSink sink : server.getSinkManager().allSinks()) {
            if (sink instanceof JdbcSink jdbcSink) {
                if (dataSource != null) {
                    jdbcSink.withDataSource(dataSource);
                    wired++;
                }
            }
        }
        if (dataSource == null) {
            log.warn("[datalake-manage] 宿主没有 DataSource，jdbc 目标将无法写入（需在宿主配置 spring.datasource.*）");
        } else if (wired > 0) {
            log.info("[datalake-manage] 已为 {} 个 JdbcSink 注入宿主 DataSource", wired);
        }
    }

    /**
     * Spring 采集器查找：从容器取 {@code PassiveCollector} Bean。
     *
     * <p>只在 CollectorManager 启动时调用，不会在 Bean 创建阶段提前实例化。</p>
     *
     * @param beanFactory Bean 工厂
     * @return 查找器
     */
    @Bean
    @ConditionalOnMissingBean(ServiceLookup.class)
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public ServiceLookup datalakeServiceLookup(ListableBeanFactory beanFactory) {
        return new SpringServiceLookup(beanFactory);
    }

    /**
     * 数据中台生命周期：容器就绪后启动，关闭前停止。
     *
     * <p>不能在 {@link #datalakeServer} 的 {@code @Bean} 方法里直接 {@code start()}：
     * 此时采集器/Sink 等 Bean 可能尚未初始化，服务端启动期会漏掉它们。交给
     * {@link SmartLifecycle} 在上下文刷新完成后启动，销毁阶段先于 Bean 销毁停止。</p>
     *
     * @param server 数据中台服务端
     * @return 生命周期
     */
    @Bean
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public SmartLifecycle datalakeServerLifecycle(DatalakeServer server) {
        return new DatalakeServerLifecycle(server);
    }

    /**
     * HTTP 入站采集器：作为 Spring Bean 供 {@code CollectorManager} 经
     * {@link SpringServiceLookup} 发现；不装配 HTTP 端口，数据经
     * {@code POST /v2/datalake/ingest/{source}} 进入。
     *
     * @return 采集器
     */
    @Bean
    @ConditionalOnMissingBean(HttpInboundCollector.class)
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public HttpInboundCollector httpInboundCollector() {
        log.info("[datalake-manage] 装配 HTTP 入站采集器（/v2/datalake/ingest/**）");
        return new HttpInboundCollector();
    }

    /**
     * 服务定义存储：与管线同库，构造时建表。
     *
     * @param dataSource 宿主数据源
     * @return 存储
     */
    @Bean
    @ConditionalOnMissingBean(DlServiceStore.class)
    @ConditionalOnSingleCandidate(DataSource.class)
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public DlServiceStore dlServiceStore(DataSource dataSource) {
        log.info("[datalake-service] 装配服务存储（表 sys_datalake_service）");
        return new DlServiceStore(dataSource);
    }

    /**
     * 服务运行时：每个服务各起一套采集器实例，宿主关闭时统一停止。
     *
     * @param server 数据湖服务端
     * @return 运行时
     */
    @Bean(destroyMethod = "stopAll")
    @ConditionalOnMissingBean(DlServiceRuntime.class)
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public DlServiceRuntime dlServiceRuntime(DatalakeServer server,
                                             ObjectProvider<TimeRawEngine> timeRawEngineProvider) {
        DlServiceRuntime runtime = new DlServiceRuntime(server.getPipelineEngine());
        TimeRawEngine engine = timeRawEngineProvider.getIfAvailable();
        if (engine != null) {
            runtime.setTimeRawEngine(engine);
            log.info("[datalake-manage] 已为服务运行时注入时间回溯引擎（事件留痕开启）");
        }
        return runtime;
    }

    /**
     * 回溯 Sink 接线：数据湖服务端构建后，把时间回溯引擎注入所有已注册的 {@code TravelHistorySink}。
     *
     * <p>Sink 由 SPI 创建、服务端构建后登记，故用 Bean 工厂方法在服务端就绪时统一接线；
     * 未装配时间回溯引擎时不接线，Sink 写入会以明确告警失败而不是伪造成功。</p>
     *
     * @param server         数据湖服务端
     * @param engineProvider 时间回溯引擎（可选）
     * @return 接线占位
     */
    @Bean
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public TravelSinkWiring datalakeTravelSinkWiring(DatalakeServer server,
                                                     ObjectProvider<TimeRawEngine> engineProvider) {
        TimeRawEngine engine = engineProvider.getIfAvailable();
        if (engine != null) {
            int wired = 0;
            boolean travelRegistered = false;
            for (var sink : server.getSinkManager().allSinks()) {
                if (sink instanceof TravelHistorySink historySink) {
                    historySink.withEngine(engine);
                    travelRegistered = true;
                    wired++;
                }
            }
            if (!travelRegistered) {
                // 宿主 lib 同时保留旧 delta-lake-starter 时，旧 HistorySink 与 TravelHistorySink
                // 同注册为 history；SPI 命中旧实现时由这里用 travel 实现覆盖，保证 CDC/事件写入回溯存储。
                server.getSinkManager().register(new TravelHistorySink().withEngine(engine));
                wired++;
                log.info("[datalake-manage] 已用 TravelHistorySink 覆盖同名 history Sink（旧 delta HistorySink 不再作为 history 写入）");
            }
            if (wired > 0) {
                log.info("[datalake-manage] 已为 {} 个回溯 Sink 注入时间回溯引擎", wired);
            }
        }
        return new TravelSinkWiring();
    }

    /**
     * 接线占位类型（动作已在工厂方法内完成，避免零 Bean 警告）。
     */
    public static final class TravelSinkWiring {
    }

    /**
     * 服务管理端点：服务 CRUD/启停、SPI 目录、订阅禁用与位点重放。
     *
     * <p>socket 会话模板经 {@code ObjectProvider} 延迟取用：宿主启用
     * {@code plugin.socket} 时快照双通道（SSE + Socket），未装配时只走 SSE，
     * 不因缺 Bean 阻断数据湖启动。</p>
     *
     * @param store   服务存储
     * @param runtime 服务运行时
     * @param server  数据湖服务端
     * @param socketTemplateProvider socket 会话模板提供者
     * @return 控制器
     */
    @Bean
    @ConditionalOnMissingBean(DlServiceController.class)
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public DlServiceController dlServiceController(DlServiceStore store,
                                                   DlServiceRuntime runtime,
                                                   DatalakeServer server,
                                                   ObjectProvider<com.chua.socket.support.session.SocketSessionTemplate> socketTemplateProvider) {
        return new DlServiceController(store, runtime, server, socketTemplateProvider);
    }

    /**
     * 数据中台管理端点：{@code datalake.enabled=true} 时生效（此时 DatalakeServer
     * 由本配置装配或宿主提供）；未启用时端点整体 404，
     * 前端据此呈现未启用空态。鉴权沿用宿主统一接口鉴权体系，不设免鉴权白名单。
     *
     * @param server          数据湖服务端
     * @param inboundCollector HTTP 入站采集器
     * @param environment     环境（读取入站令牌）
     * @return 管理端点
     */
    @Bean
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public DatalakeManageController datalakeManageController(DatalakeServer server,
                                                             ObjectProvider<HttpInboundCollector> inboundCollector,
                                                             org.springframework.core.env.Environment environment,
                                                             ObjectProvider<DlServiceRuntime> serviceRuntime) {
        String token = environment.getProperty("datalake.inbound.token", "");
        return new DatalakeManageController(server, inboundCollector.getIfAvailable(), token,
                serviceRuntime.getIfAvailable());
    }

    /**
     * 把宿主装配的 {@link ChatClient} 交给 utils 层的 AI 处理段。
     *
     * <p>AI 处理段（{@code filter-ai} / {@code parser-ai} / {@code cleaner-ai} /
     * {@code standardizer-ai}）是 SPI 实现，不能注入 Spring Bean，只能经静态入口绑定。
     * 来源按序取「{@code ChatClient} Bean → {@link com.chua.common.support.ai.chat.ChatClientCatalog#getDefault()}」；
     * 两者都没有时不启动失败：{@code /v2/datalake/stages} 会如实报 {@code available=false}，
     * 管线引用这些段时 fail-closed 丢弃并留痕。</p>
     *
     * @param chatClients 对话客户端提供者（可选）
     * @param catalogs    客户端目录提供者（可选，AI 模块装配后由注册中心提供）
     * @return 绑定器
     */
    @Bean
    @ConditionalOnMissingBean(AiStageChatClientBinder.class)
    @ConditionalOnProperty(name = "datalake.enabled", havingValue = "true")
    public AiStageChatClientBinder aiStageChatClientBinder(
            ObjectProvider<ChatClient> chatClients,
            ObjectProvider<com.chua.common.support.ai.chat.ChatClientCatalog> catalogs) {
        return new AiStageChatClientBinder(chatClients, catalogs);
    }

    /**
     * 数据中台生命周期：容器就绪后启动，关闭前停止。
     *
     * <p>放在这里而不是直接在 {@code @Bean} 方法里 {@code start()}，是为了等
     * Sink / Collector / Subscriber 等 Bean 全部初始化完成；否则服务端启动期
     * 扫描不到它们，表现为「装了扩展但没生效」。</p>
     *
     * @author CH
     * @since 4.0.0.51
     */
    static final class DatalakeServerLifecycle implements SmartLifecycle {

        /**
         * 数据中台服务端。
         */
        private final DatalakeServer server;

        /**
         * 运行标记。
         */
        private volatile boolean running;

        /**
         * 构造生命周期。
         *
         * @param server 数据中台服务端
         */
        DatalakeServerLifecycle(DatalakeServer server) {
            this.server = server;
        }

        @Override
        public void start() {
            if (running) {
                return;
            }
            server.start();
            running = true;
            log.info("[datalake-manage] 数据中台已启动（SmartLifecycle，未注入 API 服务端）");
        }

        @Override
        public void stop() {
            if (!running) {
                return;
            }
            running = false;
            server.stop();
            log.info("[datalake-manage] 数据中台已停止（SmartLifecycle）");
        }

        @Override
        public boolean isRunning() {
            return running;
        }

        @Override
        public boolean isAutoStartup() {
            return true;
        }

        @Override
        public int getPhase() {
            // 晚于普通 Bean 初始化，早于容器关闭时的默认销毁
            return Integer.MAX_VALUE - 100;
        }
    }
}
