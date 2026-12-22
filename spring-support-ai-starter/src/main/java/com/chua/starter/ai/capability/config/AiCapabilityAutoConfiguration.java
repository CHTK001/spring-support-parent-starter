package com.chua.starter.ai.capability.config;

import com.chua.common.support.ai.chat.ChatClient;
import com.chua.common.support.ai.chat.ChatClientSetting;
import com.chua.common.support.ai.chat.MemoryChatClient;
import com.chua.common.support.ai.chat.aggregate.AggregateChatClient;
import com.chua.common.support.ai.chat.aggregate.AggregateChatClientSetting;
import com.chua.common.support.ai.runtime.AiRuntimeConfig;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.deeplearning.support.paper.PaperClient;
import com.chua.starter.ai.capability.agent.AgentExecutionConfigurer;
import com.chua.starter.ai.capability.agent.AgentManager;
import com.chua.starter.ai.capability.agent.AgentRegistry;
import com.chua.starter.ai.capability.agent.AgentRuntimeResourceRegistry;
import com.chua.starter.ai.capability.agent.AgentToolAccessPolicy;
import com.chua.starter.ai.capability.agent.QueryComplexityRouter;
import com.chua.starter.ai.capability.chat.AiChatGateway;
import com.chua.starter.ai.capability.chat.ChatClientResolver;
import com.chua.starter.ai.capability.chat.ChatSkillSupport;
import com.chua.starter.ai.capability.chat.DecisionClientResolver;
import com.chua.starter.ai.capability.chat.DefaultAiChatGateway;
import com.chua.starter.ai.capability.image.ImageKeywordExtractor;
import com.chua.starter.ai.capability.input.AiInputOptimizeService;
import com.chua.starter.ai.capability.input.AiInputOptimizeServiceImpl;
import com.chua.starter.ai.capability.model.EffectiveChatModelResolver;
import com.chua.starter.ai.capability.npm.NpmPluginHostService;
import com.chua.starter.ai.capability.npm.NpmPluginManagerService;
import com.chua.starter.ai.capability.npm.NpmPluginProperties;
import com.chua.starter.ai.capability.paper.PaperImageCorrector;
import com.chua.starter.ai.capability.registry.ChatClientRegistry;
import com.chua.starter.ai.capability.rpc.AiImageRecognitionServiceImpl;
import com.chua.starter.ai.capability.search.WebPageCollectorService;
import com.chua.starter.ai.capability.search.WebSearchService;
import com.chua.starter.ai.capability.setting.GlobalSettingReader;
import com.chua.starter.ai.capability.setting.GlobalSettingStore;
import com.chua.starter.ai.capability.setting.UserContextRunner;
import com.chua.starter.ai.capability.sim.StoryStoreService;
import com.chua.starter.ai.capability.sim.StoryStoreServiceImpl;
import com.chua.starter.ai.capability.setting.UserIdentityProvider;
import com.chua.starter.ai.support.configuration.image.ImageRecognitionClientManager;
import com.chua.starter.ai.support.configuration.ocr.OcrClientManager;
import com.chua.starter.ai.support.configuration.runtime.AgentProviderFactory;
import com.chua.starter.ai.support.paper.pipeline.PaperAiService;
import com.chua.starter.ai.support.paper.pipeline.PaperScanPipeline;
import com.chua.starter.ai.support.paper.pipeline.PaperScanner;
import com.chua.starter.ai.support.paper.pipeline.setting.MarkingSettingService;
import com.chua.starter.ai.support.paper.pipeline.strategy.AnyExtractStrategy;
import com.chua.starter.ai.support.paper.pipeline.strategy.RegionAnyExtractStrategy;
import com.chua.starter.ai.support.paper.pipeline.strategy.WholeTextAnyExtractStrategy;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.core.env.Environment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * AI 能力底座自动配置：只装配对话客户端 Bean，不涉及渠道、会话、计费与持久层。
 *
 * <p>提供三件事：</p>
 * <ol>
 *   <li>{@link ChatClientRegistry}——已装配客户端的只读目录（实现 {@code ChatClientCatalog}）；</li>
 *   <li>{@link ChatClient} 聚合客户端——把 SPI 发现与容器内已有的客户端按 failover 聚合；</li>
 *   <li>YAML 配置驱动的客户端（{@code plugin.ai.chat.*}，需要 {@code enabled=true} 且密钥非空）。</li>
 * </ol>
 *
 * <p>业务侧（渠道解析、并发准入、用量计费、网关端点）仍在 api 的 AI 业务模块，
 * 通过 {@code TextChatService} 等契约消费本模块的 Bean。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@AutoConfiguration
@EnableConfigurationProperties({AiChatProperties.class, NpmPluginProperties.class})
@ComponentScan(basePackages = "com.chua.starter.ai.capability.setting")
public class AiCapabilityAutoConfiguration {

    /**
     * 已装配对话客户端的只读目录。
     *
     * @return 注册中心
     */
    @Bean
    @ConditionalOnMissingBean
    public ChatClientRegistry chatClientRegistry() {
        log.info("[AiCapability] 创建 ChatClientRegistry");
        return new ChatClientRegistry();
    }

    /**
     * YAML 配置的对话客户端。
     *
     * <p>声明在 {@link #defaultChatClient(ApplicationContext)} 之前：后者带
     * {@code @ConditionalOnMissingBean(ChatClient)}，本 bean 先注册后它就会被跳过，
     * 从而不会出现「聚合客户端」和「YAML 客户端」两个 ChatClient bean 相互干扰。</p>
     *
     * <p>只在 {@code plugin.ai.chat.enabled=true} 且 {@code app-key} 非空时创建；
     * 没配密钥的环境不会凭空多出一个必然调用失败的客户端。</p>
     *
     * @param properties YAML 配置
     * @return 对话客户端
     */
    @Bean
    @ConditionalOnProperty(prefix = "plugin.ai.chat", name = "enabled", havingValue = "true")
    @ConditionalOnExpression("'${plugin.ai.chat.app-key:}'.trim().length() > 0")
    public ChatClient yamlChatClient(AiChatProperties properties) {
        // YAML 没有指定厂商时，SPI 查不到空 provider（返回 null）。所有 OpenAI 兼容网关的
        // @Spi 都共用了 "openai" 别名，直接按它路由：没写 baseUrl 就走实现类内置默认地址。
        String provider = hasText(properties.provider())
                ? properties.provider().trim().toLowerCase(Locale.ROOT)
                : ChatClient.OPENAI_EXTENSION;
        ChatClientSetting setting = ChatClientSetting.builder()
                .provider(provider)
                .baseUrl(properties.baseUrl())
                .appKey(properties.appKey())
                .appSecret(properties.appSecret())
                .model(properties.model())
                .temperature(properties.temperature())
                .maxTokens(properties.maxTokens())
                .timeoutMillis(properties.timeoutMillis())
                .authScheme(properties.authScheme())
                .authHeader(properties.authHeader())
                .authPrefix(properties.authPrefix())
                .proxy(properties.proxy())
                .build();
        ChatClient client = ChatClient.create(setting);
        if (client == null) {
            throw new IllegalStateException("[AiCapability] 无法创建对话客户端，provider=" + provider);
        }
        log.info("[AiCapability] 已按 YAML 配置装配对话客户端: provider={}, model={}, baseUrl={}",
                provider,
                properties.model(),
                properties.baseUrl() == null ? "(实现类默认)" : properties.baseUrl());
        return client;
    }

    /**
     * 默认对话客户端（聚合客户端）。
     *
     * <p>通过 SPI 与容器收集 {@link ChatClient} 实现，聚合为 failover 客户端；
     * 一个实现都找不到时返回 null，由业务层明确报告「未配置可用 AI 客户端」。</p>
     *
     * @param applicationContext Spring 上下文
     * @return 聚合客户端，未发现实现时为 null
     */
    @Bean
    @ConditionalOnMissingBean
    public ChatClient defaultChatClient(ApplicationContext applicationContext) {
        log.info("[AiCapability] 发现 ChatClient 实现...");

        // collect() 返回不可变集合，removeIf 会抛 UnsupportedOperationException，必须先拷成可变列表
        List<ChatClient> spiClients = new ArrayList<>(ServiceProvider.of(ChatClient.class).collect());
        // 剔除演示用的内存客户端：它永远「成功」返回固定文案，一旦进入 failover 聚合且排在
        // 前面（SPI 收集顺序），真实供应商永远不会被调用，RAG 会静默产出「内存模式」假答案。
        spiClients.removeIf(c -> c instanceof MemoryChatClient);
        log.info("[AiCapability] SPI 发现 {} 个 ChatClient（已剔除内存演示客户端）", spiClients.size());

        Map<String, ChatClient> springClients = applicationContext.getBeansOfType(ChatClient.class);
        // 排除注册中心自身
        springClients.values().removeIf(c -> c instanceof ChatClientRegistry);

        log.info("[AiCapability] Spring 容器中有 {} 个 ChatClient Bean", springClients.size());

        if (spiClients.isEmpty() && springClients.isEmpty()) {
            log.warn("[AiCapability] 未发现任何 ChatClient 实现");
            return null;
        }

        AggregateChatClientSetting config = new AggregateChatClientSetting();
        config.setStrategy("failover");
        AggregateChatClient aggregate = new AggregateChatClient(config);
        // 必须把发现到的客户端**真正装载进聚合路由**，否则聚合是空壳：
        // AggregateChatClient 只持有 allClients，配置里的 clients 是「provider/apiKey」
        // 这类描述性 DTO，装不下已经是实例的 ChatClient，只能用 addClient 注入。
        List<ChatClient> loaded = new ArrayList<>(spiClients);
        int index = 0;
        for (ChatClient client : spiClients) {
            aggregate.addClient("spi-" + index++, null, 1, client);
        }
        for (Map.Entry<String, ChatClient> entry : springClients.entrySet()) {
            // 同一个实例可能既被 SPI 发现又被 Spring 收录，按身份去重避免重复装载
            if (loaded.contains(entry.getValue())) {
                continue;
            }
            loaded.add(entry.getValue());
            aggregate.addClient(entry.getKey(), null, 1, entry.getValue());
        }
        log.info("[AiCapability] 聚合客户端装载完成: spi={} spring={} 聚合内实例={}",
                spiClients.size(), springClients.size(), aggregate.clientCount());
        if (aggregate.clientCount() == 0) {
            // 走到这里说明发现到的客户端都装载失败，宁可返回 null 让上层明确报
            // 「未配置可用 AI 客户端」，也不要交出一个必然抛 No clients configured 的空壳
            log.error("[AiCapability] 聚合客户端为空，对话能力不可用");
            return null;
        }
        return aggregate;
    }

    /**
     * 默认 AI 对话网关：按 AI 控制台 runtime 配置解析客户端并支持重试/探活。
     *
     * <p>宿主自定义 {@link AiChatGateway} Bean 时自动跳过；无 {@link AiRuntimeConfig}
     * 与可用 {@link ChatClient} 时仍可创建，能力探测返回不可用。</p>
     */
    @Bean
    @ConditionalOnMissingBean(AiChatGateway.class)
    public AiChatGateway defaultAiChatGateway(ObjectProvider<AiRuntimeConfig> runtimeConfig,
                                              ObjectProvider<ChatClient> chatClientProvider) {
        return new DefaultAiChatGateway(runtimeConfig.getIfAvailable(), chatClientProvider);
    }

    /**
     * Agent 原生运行时资源保留池（租约/空闲回收/上限）。
     */
    @Bean
    @ConditionalOnMissingBean
    public AgentRuntimeResourceRegistry agentRuntimeResourceRegistry(Environment environment) {
        int maximumResources = environment.getProperty(
                "plugin.ai.agent.runtime.maximum-resources", Integer.class, 16);
        long idleSeconds = environment.getProperty(
                "plugin.ai.agent.runtime.idle-seconds", Long.class, 600L);
        return new AgentRuntimeResourceRegistry(maximumResources, idleSeconds);
    }

    /**
     * Agent 工具访问策略；全局设置或身份契约缺失时按收紧降级。
     */
    @Bean
    @ConditionalOnMissingBean
    public AgentToolAccessPolicy agentToolAccessPolicy(ObjectProvider<GlobalSettingReader> settings,
                                                       ObjectProvider<UserIdentityProvider> identity) {
        return new AgentToolAccessPolicy(settings.getIfAvailable(), identity.getIfAvailable());
    }

    /**
     * Agent 执行配置装配器；决策解析器与用户上下文执行器缺失时降级。
     */
    @Bean
    @ConditionalOnMissingBean
    public AgentExecutionConfigurer agentExecutionConfigurer(
            ObjectProvider<DecisionClientResolver> decisions,
            AgentRuntimeResourceRegistry runtimeResources,
            ObjectProvider<UserContextRunner> userContextRunner) {
        return new AgentExecutionConfigurer(decisions.getIfAvailable(), runtimeResources,
                userContextRunner.getIfAvailable());
    }

    /**
     * 查询复杂度路由器；设置或模型解析契约缺失时路由返回 null。
     */
    @Bean
    @ConditionalOnMissingBean
    public QueryComplexityRouter queryComplexityRouter(ObjectProvider<GlobalSettingReader> settings,
                                                       ObjectProvider<EffectiveChatModelResolver> models) {
        return new QueryComplexityRouter(settings.getIfAvailable(), models.getIfAvailable());
    }

    /**
     * 阅卷运行时设置服务。
     */
    @Bean
    @ConditionalOnMissingBean
    public MarkingSettingService markingSettingService() {
        return new MarkingSettingService();
    }

    /**
     * 试卷 AI 服务（组卷/批改/告警）。
     */
    @Bean
    @ConditionalOnMissingBean
    public PaperAiService paperAiService() {
        return new PaperAiService();
    }

    /**
     * 任意卷整卷文本提取策略（默认）。
     */
    @Bean
    @ConditionalOnMissingBean
    public WholeTextAnyExtractStrategy wholeTextAnyExtractStrategy() {
        return new WholeTextAnyExtractStrategy();
    }

    /**
     * 任意卷按版面区域提取策略。
     */
    @Bean
    @ConditionalOnMissingBean
    public RegionAnyExtractStrategy regionAnyExtractStrategy() {
        return new RegionAnyExtractStrategy();
    }

    /**
     * 试卷 OCR 扫描器；OCR 客户端缺失时扫描结果为空并降级。
     */
    @Bean
    @ConditionalOnMissingBean
    public PaperScanner paperScanner(ObjectProvider<PaperClient> paperProvider,
                                     PaperAiService paperAiService,
                                     List<AnyExtractStrategy> anyExtractStrategies) {
        return new PaperScanner(paperProvider, paperAiService, anyExtractStrategies);
    }

    /**
     * 试卷扫描管线；版面纠偏实现缺失时跳过纠偏。
     */
    @Bean
    @ConditionalOnMissingBean
    public PaperScanPipeline paperScanPipeline(PaperScanner paperScanner,
                                               ObjectProvider<PaperImageCorrector> layoutCorrector) {
        return new PaperScanPipeline(layoutCorrector.getIfAvailable(), paperScanner);
    }

    /**
     * 图像底库关键词提取器；OCR/模型解析契约缺失时返回空关键词。
     */
    @Bean
    @ConditionalOnMissingBean
    public ImageKeywordExtractor imageKeywordExtractor(ObjectProvider<GlobalSettingReader> settingReader,
                                                       ObjectProvider<OcrClientManager> ocrClientManager,
                                                       ObjectProvider<ChatClientResolver> chatClientResolver) {
        return new ImageKeywordExtractor(settingReader.getIfAvailable(),
                ocrClientManager.getIfAvailable(), chatClientResolver.getIfAvailable());
    }

    /**
     * 剧本模拟本地文件存储；设置读取器缺失时使用默认目录与自动建目录。
     */
    @Bean
    @ConditionalOnMissingBean
    public StoryStoreService storyStoreService(ObjectProvider<GlobalSettingReader> settingReader) {
        return new StoryStoreServiceImpl(settingReader.getIfAvailable());
    }

    /**
     * 网页采集服务（SSRF 防护 + 正文提取）。
     */
    @Bean
    @ConditionalOnMissingBean
    public WebPageCollectorService webPageCollectorService() {
        return new WebPageCollectorService();
    }

    /**
     * 输入优化服务；设置读取或模型解析契约缺失时返回不可用/原文结果。
     */
    @Bean
    @ConditionalOnMissingBean
    public AiInputOptimizeService aiInputOptimizeService(ObjectProvider<GlobalSettingReader> settingReader,
                                                         ObjectProvider<ChatClientRegistry> chatClientRegistry,
                                                         ObjectProvider<ChatClientResolver> chatClientResolver) {
        return new AiInputOptimizeServiceImpl(settingReader.getIfAvailable(),
                chatClientRegistry.getIfAvailable(), chatClientResolver.getIfAvailable());
    }

    /**
     * 联网搜索服务；设置读取器缺失时按默认配置降级。
     */
    @Bean
    @ConditionalOnMissingBean
    public WebSearchService webSearchService(ObjectProvider<ObjectMapper> objectMapper,
                                             ObjectProvider<GlobalSettingReader> settings) {
        return new WebSearchService(objectMapper.getIfAvailable(ObjectMapper::new), settings.getIfAvailable());
    }

    /**
     * 图片 AI 能力 RPC 提供者；视觉客户端缺失时返回空结果降级。
     */
    @Bean
    @ConditionalOnMissingBean
    public AiImageRecognitionServiceImpl aiImageRecognitionService(
            ObjectProvider<ImageRecognitionClientManager> recognitionClientManager) {
        return new AiImageRecognitionServiceImpl(recognitionClientManager.getIfAvailable());
    }

    /**
     * npm 中间件安装管理；全局设置存储缺失时台账不持久化。
     */
    @Bean
    @ConditionalOnMissingBean
    public NpmPluginManagerService npmPluginManagerService(
            NpmPluginProperties properties, ObjectProvider<GlobalSettingStore> settingStore) {
        return new NpmPluginManagerService(properties, settingStore.getIfAvailable());
    }

    /**
     * npm 中间件 Node 侧车宿主。
     */
    @Bean
    @ConditionalOnMissingBean
    public NpmPluginHostService npmPluginHostService(NpmPluginProperties properties,
                                                     NpmPluginManagerService managerService) {
        return new NpmPluginHostService(properties, managerService);
    }

    /**
     * 已安装技能支撑；设置契约缺失时禁用名单为空且不允许切换。
     */
    @Bean
    @ConditionalOnMissingBean
    public ChatSkillSupport chatSkillSupport(Environment environment,
                                             ObjectProvider<GlobalSettingReader> settingReader,
                                             ObjectProvider<GlobalSettingStore> settingStore) {
        String skillsRoot = environment.getProperty("nomifun.skills-root", "./skills");
        String skillsAgentRoot = environment.getProperty("nomifun.skills-agent-root", "~/.agents/skills");
        return new ChatSkillSupport(skillsRoot, skillsAgentRoot,
                settingReader.getIfAvailable(), settingStore.getIfAvailable());
    }

    /**
     * Agent 运行时实例管理器；引擎工厂缺失时创建实例会返回可读错误。
     */
    @Bean
    @ConditionalOnMissingBean
    public AgentManager agentManager(ObjectProvider<AgentProviderFactory> agentProviderFactory) {
        return new AgentManager(agentProviderFactory.getIfAvailable());
    }

    /**
     * Agent 名称/分组/能力索引；原生 MCP 与技能配置由业务侧通过契约后续注入。
     */
    @Bean
    @ConditionalOnMissingBean
    public AgentRegistry agentRegistry(ObjectProvider<AgentProviderFactory> agentProviderFactory) {
        return new AgentRegistry(agentProviderFactory.getIfAvailable());
    }

    /**
     * 是否有文本（避免为一点点判断引入 spring-core 的 StringUtils 依赖）。
     *
     * @param value 待判断值
     * @return 非空且不是纯空白
     */
    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
