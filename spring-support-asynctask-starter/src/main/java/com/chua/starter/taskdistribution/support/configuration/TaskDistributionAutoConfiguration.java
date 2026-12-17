package com.chua.starter.taskdistribution.support.configuration;

import com.chua.asynctask.dispatch.DispatchTaskHandler;
import com.chua.asynctask.dispatch.HttpTaskDispatchClient;
import com.chua.asynctask.dispatch.LocalTaskDispatchClient;
import com.chua.asynctask.dispatch.RoutingTaskDispatchClient;
import com.chua.asynctask.dispatch.TaskDispatchClient;
import com.chua.asynctask.dispatch.TaskExecutorDispatcherListener;
import com.chua.common.support.scatter.Scatter;
import com.chua.starter.taskdistribution.support.discovery.ScatterNodeSynchronizer;
import com.chua.common.support.taskdistribution.dispatcher.DispatcherProvider;
import com.chua.common.support.taskdistribution.dispatcher.InMemoryDispatcherProvider;
import com.chua.common.support.taskdistribution.journal.FileResultJournal;
import com.chua.common.support.taskdistribution.journal.MemoryResultJournal;
import com.chua.common.support.taskdistribution.journal.ResultJournal;
import com.chua.common.support.taskdistribution.journal.ResultSender;
import com.chua.common.support.taskdistribution.journal.ResultWriteBack;
import com.chua.common.support.taskdistribution.manager.ResultBuffer;
import com.chua.common.support.taskdistribution.manager.TaskManager;
import com.chua.common.support.taskdistribution.node.NodeMeta;
import com.chua.common.support.taskdistribution.node.NodeTable;
import com.chua.common.support.taskdistribution.spi.TaskExecutor;
import com.chua.common.support.taskdistribution.spi.TaskExecutorRegistry;
import com.chua.common.support.taskdistribution.store.FileTaskStore;
import com.chua.common.support.taskdistribution.store.InMemoryTaskStore;
import com.chua.common.support.taskdistribution.store.TaskStore;
import com.chua.common.support.taskdistribution.task.TaskIdGenerator;
import com.chua.starter.common.support.serviceinfo.ServiceInfoContributor;
import com.chua.starter.taskdistribution.support.mapper.TaskStoreMapper;
import com.chua.starter.taskdistribution.support.properties.TaskDistributionProperties;
import com.chua.starter.taskdistribution.support.store.DbTaskStore;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import com.chua.common.support.utils.StringUtils;
import com.chua.common.support.utils.ThreadUtils;

/**
 * 任务分发自动配置（已并入异步任务模块）。
 *
 * <p>装配任务分发内核：节点表、任务管理器、派发器、执行器注册中心、派发客户端与
 * {@code dispatch} 任务类型。派发器必须挂 {@link TaskExecutorDispatcherListener}，
 * 否则任务只出队不执行。</p>
 *
 * @since 4.0.0.42
 * @author CH
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(TaskDistributionProperties.class)
@ConditionalOnProperty(prefix = "plugin.taskdistribution", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TaskDistributionAutoConfiguration {

    /**
     * 内存存储 Bean（{@code store-type=memory}，缺省）。
     *
     * @return TaskStore 实例
     */
    @Bean
    @ConditionalOnProperty(prefix = "plugin.taskdistribution", name = "store-type",
            havingValue = "memory", matchIfMissing = true)
    public TaskStore memoryTaskStore() {
        return new InMemoryTaskStore();
    }

    /**
     * 文件存储 Bean（{@code store-type=file}）。
     *
     * @param properties 配置属性
     * @return TaskStore 实例
     */
    @Bean
    @ConditionalOnProperty(prefix = "plugin.taskdistribution", name = "store-type", havingValue = "file")
    public TaskStore fileTaskStore(TaskDistributionProperties properties) {
        log.info("任务分发使用文件存储: {}", properties.getStorePath());
        return new FileTaskStore(properties.getStorePath());
    }

    /**
     * 数据库存储装配（宿主持有 MyBatis 时按需启用）。
     *
     * @since 4.0.0.42
     * @author CH
     */
    @Configuration
    @ConditionalOnClass(name = "org.apache.ibatis.session.SqlSessionFactory")
    @ConditionalOnProperty(prefix = "plugin.taskdistribution", name = "store-type", havingValue = "db")
    static class DbStoreConfiguration {

        /**
         * 任务存储 Mapper。
         *
         * @param sqlSessionFactory MyBatis 会话工厂
         * @return Mapper 工厂 Bean
         */
        @Bean
        @ConditionalOnMissingBean
        public MapperFactoryBean<TaskStoreMapper> taskStoreMapper(SqlSessionFactory sqlSessionFactory) {
            MapperFactoryBean<TaskStoreMapper> factory = new MapperFactoryBean<>(TaskStoreMapper.class);
            factory.setSqlSessionFactory(sqlSessionFactory);
            return factory;
        }

        /**
         * 数据库任务存储。
         *
         * @param mapper 存储 Mapper
         * @return 存储
         */
        @Bean
        @ConditionalOnMissingBean(TaskStore.class)
        public TaskStore dbTaskStore(TaskStoreMapper mapper) {
            log.info("任务分发使用数据库存储");
            return new DbTaskStore(mapper);
        }
    }

    /**
     * 节点注册表 Bean。
     *
     * @return NodeTable 实例
     */
    @Bean(destroyMethod = "destroy")
    @ConditionalOnMissingBean
    public NodeTable nodeTable() {
        return new NodeTable();
    }

    /**
     * 任务管理器 Bean（启动时自动恢复未完成任务）。
     *
     * @param store 持久化存储（可选，无则纯内存）
     * @return TaskManager 实例
     */
    @Bean(destroyMethod = "destroy")
    @ConditionalOnMissingBean
    public TaskManager taskManager(org.springframework.beans.factory.ObjectProvider<TaskStore> storeProvider) {
        TaskManager manager = new TaskManager();
        TaskStore store = storeProvider.getIfAvailable();
        if (store != null) {
            manager.setStore(store);
            List<?> recovered = manager.recover();
            if (!recovered.isEmpty()) {
                log.info("任务管理器已恢复 {} 个未完成任务", recovered.size());
            }
        }
        return manager;
    }

    /**
     * 结果缓冲器 Bean。
     *
     * @return ResultBuffer 实例
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public ResultBuffer resultBuffer() {
        return new ResultBuffer();
    }

    /**
     * 执行器注册中心 Bean。
     *
     * @return TaskExecutorRegistry 实例
     */
    @Bean
    @ConditionalOnMissingBean
    public TaskExecutorRegistry taskExecutorRegistry() {
        return new TaskExecutorRegistry();
    }

    /**
     * 派发提供者 Bean（内存实现 + 执行器桥）。
     *
     * @param properties 配置属性
     * @param taskManager 任务管理器
     * @param executorRegistry 执行器注册中心
     * @return DispatcherProvider 实例
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public DispatcherProvider dispatcherProvider(TaskDistributionProperties properties,
                                                 TaskManager taskManager,
                                                 TaskExecutorRegistry executorRegistry,
                                                 org.springframework.beans.factory.ObjectProvider<ResultWriteBack> writeBackProvider,
                                                 org.springframework.core.env.Environment environment) {
        int batchSize = properties.getBatchSize();
        int consumerThreads = properties.getConsumerThreads();
        InMemoryDispatcherProvider provider = new InMemoryDispatcherProvider(
                InMemoryDispatcherProvider.DEFAULT_CAPACITY, batchSize, consumerThreads);
        provider.listener(new TaskExecutorDispatcherListener(taskManager, executorRegistry,
                resolveNodeId(properties, environment), writeBackProvider.getIfAvailable()));
        provider.start();
        return provider;
    }

    /**
     * 待写回结果流水 Bean（执行节点本地持久化：{@code memory} / {@code file}）。
     *
     * @param properties 配置
     * @return 流水
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public ResultJournal resultJournal(TaskDistributionProperties properties) {
        String storeType = properties.getJournalStoreType();
        if (storeType == null || storeType.isBlank()) {
            storeType = properties.getStoreType();
        }
        boolean file = "file".equalsIgnoreCase(storeType) || "db".equalsIgnoreCase(storeType);
        if (!file) {
            return new MemoryResultJournal();
        }
        String dir = properties.getJournalPath();
        if (dir == null || dir.isBlank()) {
            String base = properties.getStorePath();
            dir = (base == null || base.isBlank() ? "./data/taskstore" : base.replaceAll("[/\\\\]+$", "")) + "/results";
        }
        log.info("任务结果写回流水目录: {}", dir);
        return new FileResultJournal(java.nio.file.Paths.get(dir));
    }

    /**
     * 结果写回器 Bean：执行完成后把结果重试写回派发节点（{@code source-url}）。
     *
     * @param properties 配置
     * @param journal    流水
     * @return 写回器（已启动）
     */
    /**
     * 任务实时推送（SSE）：任务状态变化时推 task-changed / task-completed。
     *
     * @param taskManager 任务管理器
     * @return 推送服务
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public com.chua.starter.taskdistribution.support.stream.TaskDistributionStream taskDistributionStream(
            TaskManager taskManager) {
        return new com.chua.starter.taskdistribution.support.stream.TaskDistributionStream(taskManager);
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public ResultWriteBack resultWriteBack(TaskDistributionProperties properties, ResultJournal journal) {
        java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder()
                .connectTimeout(java.time.Duration.ofMillis(properties.getConnectTimeoutMs()))
                .followRedirects(java.net.http.HttpClient.Redirect.NEVER)
                .build();
        String token = properties.getToken();
        ResultSender sender = envelope -> {
            String base = envelope.sourceUrl().replaceAll("/+$", "");
            java.net.http.HttpRequest.Builder builder = java.net.http.HttpRequest.newBuilder(
                            java.net.URI.create(base + "/v2/taskdistribution/task/result"))
                    .timeout(java.time.Duration.ofMillis(properties.getConnectTimeoutMs()))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(
                            envelope.resultJson(), java.nio.charset.StandardCharsets.UTF_8));
            if (token != null && !token.isBlank()) {
                builder.header("X-Task-Token", token);
            }
            java.net.http.HttpResponse<String> response = client.send(builder.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            boolean ok = response.statusCode() >= 200 && response.statusCode() < 300;
            if (!ok) {
                log.warn("写回派发节点失败: taskId={}, status={}", envelope.taskId(), response.statusCode());
            }
            return ok;
        };
        ResultWriteBack writeBack = new ResultWriteBack(journal, sender,
                properties.getWriteBackIntervalMs(),
                properties.getWriteBackBaseBackoffMs(),
                properties.getWriteBackMaxBackoffMs());
        writeBack.start();
        return writeBack;
    }

    /**
     * 本机派发客户端（工作端提交入口使用）。
     *
     * @param taskManager 任务管理器
     * @param dispatcherProvider 派发器
     * @param properties 配置
     * @param environment 环境
     * @return 本机客户端
     */
    @Bean(destroyMethod = "close")
    public LocalTaskDispatchClient localTaskDispatchClient(TaskManager taskManager,
                                                           DispatcherProvider dispatcherProvider,
                                                           TaskDistributionProperties properties,
                                                           org.springframework.core.env.Environment environment) {
        return new LocalTaskDispatchClient(taskManager, dispatcherProvider,
                resolveNodeId(properties, environment));
    }

    /**
     * 派发客户端（有配置工作端时按目标路由，否则只走本机）。
     *
     * @param localTaskDispatchClient 本机客户端
     * @param nodeTable 节点表
     * @param properties 配置
     * @return 派发客户端
     */
    @Bean(destroyMethod = "close")
    @Primary
    @ConditionalOnMissingBean(name = "taskDispatchClient")
    public TaskDispatchClient taskDispatchClient(LocalTaskDispatchClient localTaskDispatchClient,
                                                 NodeTable nodeTable,
                                                 TaskManager taskManager,
                                                 TaskDistributionProperties properties,
                                                 org.springframework.beans.factory.ObjectProvider<Scatter> scatterProvider) {
        Scatter scatter = scatterProvider.getIfAvailable();
        boolean hasScatter = scatter != null && properties.isScatterEnabled();
        if ((properties.getNodes() == null || properties.getNodes().isEmpty()) && !hasScatter) {
            return localTaskDispatchClient;
        }
        String localNodeId = localTaskDispatchClient.nodeId();
        if (hasScatter && scatter.discovery().getSetting() != null
                && scatter.discovery().getSetting().getNodeId() != null) {
            // scatter 的业务条目 serverId 是 nodeId:http，派发时要把本机排除
            localNodeId = scatter.discovery().getSetting().getNodeId() + ":http";
        }
        HttpTaskDispatchClient remote = new HttpTaskDispatchClient(nodeTable,
                localNodeId, properties.getToken(), 0, properties.getConnectTimeoutMs())
                .sourceNodeId(localTaskDispatchClient.nodeId())
                .sourceUrl(properties.getSourceUrl())
                .shadowTaskManager(taskManager);
        return new RoutingTaskDispatchClient(localTaskDispatchClient, remote, nodeTable);
    }

    /**
     * scatter 节点同步：把发现到的 http 业务端点自动登记为工作端。
     *
     * @param nodeTable 节点表
     * @param properties 配置
     * @param scatterProvider scatter 聚合入口
     * @return 同步器
     */
    @Bean(destroyMethod = "close")
    public ScatterNodeSynchronizer taskDistributionScatterNodeSynchronizer(
            NodeTable nodeTable,
            TaskDistributionProperties properties,
            org.springframework.beans.factory.ObjectProvider<Scatter> scatterProvider) {
        ScatterNodeSynchronizer synchronizer = new ScatterNodeSynchronizer(
                nodeTable, scatterProvider.getIfAvailable(), properties);
        synchronizer.start();
        return synchronizer;
    }

    /**
     * {@code dispatch} 任务类型（派发任务）。
     *
     * @param taskDispatchClient 派发客户端
     * @return 处理器
     */
    @Bean
    @ConditionalOnMissingBean(name = "dispatchTaskHandler")
    public DispatchTaskHandler dispatchTaskHandler(TaskDispatchClient taskDispatchClient) {
        return new DispatchTaskHandler(taskDispatchClient);
    }

    /**
     * Web 管理端点装配（无 MVC / Servlet 运行时整体跳过，不把非 Web 宿主拖崩）。
     *
     * @since 4.0.0.51
     * @author CH
     */
    @Configuration
    @ConditionalOnClass(name = {"org.springframework.web.servlet.DispatcherServlet",
            "jakarta.servlet.http.HttpServletRequest"})
    static class WebConfiguration {

        /**
         * 任务分发管理接口。
         *
         * @param taskManager             任务管理器
         * @param nodeTable               节点注册表
         * @param dispatcherProvider      派发提供者
         * @param resultBuffer            结果缓冲器
         * @param localTaskDispatchClient 本机派发客户端
         * @param properties              配置
         * @return 控制器
         */
        @Bean
        @ConditionalOnMissingBean
        public com.chua.starter.taskdistribution.support.controller.TaskDistributionController
        taskDistributionController(TaskManager taskManager,
                                   NodeTable nodeTable,
                                   DispatcherProvider dispatcherProvider,
                                   ResultBuffer resultBuffer,
                                   com.chua.asynctask.dispatch.LocalTaskDispatchClient localTaskDispatchClient,
                                   TaskDistributionProperties properties,
                                   com.chua.asynctask.dispatch.TaskDispatchClient taskDispatchClient,
                                   TaskExecutorRegistry executorRegistry,
                                   com.chua.starter.taskdistribution.support.stream.TaskDistributionStream stream) {
            return new com.chua.starter.taskdistribution.support.controller.TaskDistributionController(
                    taskManager, nodeTable, dispatcherProvider, resultBuffer, localTaskDispatchClient, properties,
                    taskDispatchClient, executorRegistry, stream);
        }
    }

    /**
     * 初始化节点标识、注册配置的工作端节点并自动注册任务执行器。
     *
     * @param properties 配置属性
     * @param registry   执行器注册中心
     * @param nodeTable  节点注册表
     * @param executors  用户自定义任务执行器列表
     * @return 应用启动初始化器
     */
    @Bean
    public ApplicationRunner taskDistributionInitializer(
            TaskDistributionProperties properties,
            TaskExecutorRegistry registry,
            NodeTable nodeTable,
            @Autowired(required = false)
            List<TaskExecutor<?>> executors) {
        return args -> {
            String nodeId = properties.getNodeId();
            if (StringUtils.isEmpty(nodeId)) {
                nodeId = "node-" + System.currentTimeMillis();
                properties.setNodeId(nodeId);
            }
            TaskIdGenerator.setDefaultNodeId(nodeId);
            registerConfiguredNodes(nodeTable, properties);
            log.info("任务分发初始化完成, nodeId: {}, strategy: {}, batchSize: {}, consumerThreads: {}",
                    nodeId, properties.getStrategy(), properties.getBatchSize(), properties.getConsumerThreads());

            if (executors != null) {
                for (TaskExecutor<?> executor : executors) {
                    registry.register(executor);
                    log.debug("注册任务执行器: {}", executor.taskType());
                }
            }
        };
    }

    /**
     * 工作端节点保活：配置节点超过心跳超时会被标记离线，这里按周期重新登记。
     *
     * @param nodeTable 节点表
     * @param properties 配置
     * @return 保活器
     */
    @Bean(destroyMethod = "close")
    public NodeKeepalive taskDistributionNodeKeepalive(NodeTable nodeTable,
                                                       TaskDistributionProperties properties) {
        return new NodeKeepalive(nodeTable, properties);
    }

    /**
     * 任务分发的服务信息贡献者。
     *
     * @param properties 配置属性
     * @return ServiceInfoContributor
     */
    @Bean
    public ServiceInfoContributor taskDistributionServiceInfoContributor(TaskDistributionProperties properties) {
        return registry -> registry.registerFlag("taskdistribution", "任务分发", true,
                "任务分发能力（已并入异步任务模块）",
                "[存储: " + properties.getStoreType() + " 策略: " + properties.getStrategy()
                        + " 工作端: " + (properties.getNodes() == null ? 0 : properties.getNodes().size()) + "]");
    }

    /**
     * 解析节点标识：显式配置优先，否则按应用名推导并回写配置。
     *
     * @param properties 配置
     * @param environment 环境
     * @return 节点标识
     */
    private static String resolveNodeId(TaskDistributionProperties properties,
                                        org.springframework.core.env.Environment environment) {
        String nodeId = properties.getNodeId();
        if (nodeId == null || nodeId.isBlank()) {
            String applicationName = environment.getProperty("spring.application.name");
            nodeId = applicationName == null || applicationName.isBlank() ? "local" : applicationName;
            properties.setNodeId(nodeId);
        }
        return nodeId;
    }

    /**
     * 登记配置的工作端节点。
     *
     * @param nodeTable 节点表
     * @param properties 配置
     */
    private static void registerConfiguredNodes(NodeTable nodeTable, TaskDistributionProperties properties) {
        if (properties.getNodes() == null) {
            return;
        }
        for (TaskDistributionProperties.NodeConfig config : properties.getNodes()) {
            if (config == null || StringUtils.isEmpty(config.getNodeId())) {
                continue;
            }
            nodeTable.register(NodeMeta.builder()
                    .nodeId(config.getNodeId())
                    .nodeType(config.getType())
                    .host(config.getHost())
                    .port(config.getPort())
                    .tags(config.getTags() == null ? null : new java.util.LinkedHashMap<>(config.getTags()))
                    .weight(config.getWeight())
                    .build());
        }
    }

    /**
     * 配置节点保活器。
     *
     * @since 4.0.0.51
     * @author CH
     */
    static final class NodeKeepalive implements AutoCloseable {

        /**
         * 保活周期（毫秒，小于 NodeTable 的 60 秒心跳超时）
         */
        private static final long PERIOD_MS = 20_000L;

        /**
         * 调度器，无配置节点时为 null
         */
        private final ScheduledExecutorService scheduler;

        /**
         * 构造。
         *
         * @param nodeTable 节点表
         * @param properties 配置
         */
        NodeKeepalive(NodeTable nodeTable, TaskDistributionProperties properties) {
            if (properties.getNodes() == null || properties.getNodes().isEmpty()) {
                this.scheduler = null;
                return;
            }
            this.scheduler = new java.util.concurrent.ScheduledThreadPoolExecutor(1,
                    ThreadUtils.newThreadFactory("taskdistribution-node-keepalive"));
            this.scheduler.scheduleAtFixedRate(
                    () -> registerConfiguredNodes(nodeTable, properties),
                    PERIOD_MS, PERIOD_MS, TimeUnit.MILLISECONDS);
        }

        /**
         * 停止保活。
         */
        @Override
        public void close() {
            if (scheduler != null) {
                scheduler.shutdownNow();
            }
        }
    }
}
