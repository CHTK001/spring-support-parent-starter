# spring-support-ai-starter

AI 能力底座：提供对话客户端装配与无持久层 AI 能力（纯工具、检索/网页采集、流式帧、npm 中间件、图像识别 RPC、Agent 运行时索引、输入优化等），不含渠道、会话、业务实体、计费与任何业务表。

2026-12-18 按「parent 提供能力 / api 承载业务」拆分后新建。原 `spring-api-support-common-ai-starter` 里的对话客户端装配（`ChatClientRegistry`、`AiChatProperties`、聚合客户端）迁到这里；渠道、会话、网关端点、用量计费仍留在 api。

## 依赖坐标

```xml
<dependency>
  <groupId>com.chua</groupId>
  <artifactId>spring-support-ai-starter</artifactId>
</dependency>
```

## 提供什么

| Bean / 内容 | 类型 | 说明 |
| --- | --- | --- |
| `chatClientRegistry` | `ChatClientRegistry` | 只读目录，实现 `com.chua.common.support.ai.chat.ChatClientCatalog` |
| `defaultAiChatGateway` / `agentRuntimeResourceRegistry` / `agentToolAccessPolicy` / `agentExecutionConfigurer` / `queryComplexityRouter` / `markingSettingService` / `paperAiService` / `paperScanner` / `paperScanPipeline` / 2 个提取策略 | `capability.chat`、`capability.agent`、`support.paper` | `AiCapabilityAutoConfiguration` 以 `@Bean @ConditionalOnMissingBean` 默认装配；依赖 API 契约（设置、身份、决策、模型解析、用户上下文、版面纠偏）缺失时用 `ObjectProvider`/可空降级，单引本 starter 零配置可启动，宿主自定义同类型 Bean 时自动跳过默认实现 |
| `yamlChatClient` | `ChatClient` | 由 `plugin.ai.chat.*` 配置驱动；`enabled=true` 且 `app-key` 非空才创建 |
| `defaultChatClient` | `ChatClient` | 聚合客户端（failover）：SPI 发现 + 容器内客户端，剔除 `MemoryChatClient`，按实例去重 |
| 能力契约 | `capability.*` | `GlobalSettingReader`、`EffectiveChatModelResolver`、`ChatClientResolver`、`DecisionClientResolver`、`UsageRecorder`、`AiCapabilityException`（含 `FORBIDDEN`）；存储/身份/模型端口 `GlobalSettingStore`、`UserSettingStore`、`UserIdentityProvider`（含 `requireUserId()`/`isAdmin()`）、`UserContextRunner`（含 `capture()/wrap()`）、`ModelParamStore`、`ModelRegistryAccess`；Agent 执行契约 `BypassableRiskAdjudicator` |
| 设置分组 SPI 与工具 | `capability.setting.*` | 28 个 `GlobalSettingProvider`（全部收齐到 `capability.setting.provider`）、`AiSettingsYamlProperties`、`GlobalSettingDefinitions`、`ModelIds` |
| 设置/模型解析实现 | `support.configuration.*` | `configuration.client` 6 个实现（`DefaultGlobalSettingReader`、`GlobalSettingInitializer`、`DefaultEffectiveChatModelResolver`、`OnnxModelParamService`、`ExternalModelSupport`、`ModelParamBridge`）+ `configuration.properties`（`DefaultModelProperties`、`DefaultModelResolver`）+ `StreamTimeoutApplier`；由 api `@ComponentScan("com.chua.starter.ai.support")` 发现 |
| 运行时/设置事件 | `capability.runtime`、`capability.setting` | `DefaultAiRuntimeConfig`、`AgentEngineDefaultMigrator`（由 api `AiConfiguration` 扫描发现）、`SettingChangedEvent`、`capability.rag.RagProperties` |
| 视觉纯助手与引擎管理器 | `capability.ocr`、`capability.paper`、`support.configuration.{face,image,layout,ocr,paper,reid,rag,onnx,runtime}` | `OcrImagePreprocessor`、`PaperImagePreprocessor`、`PaperImageCorrector`；`FaceClientManager`/`ImageRecognitionClientManager`/`ColorizeClientManager`/`LayoutClientManager`/`OcrClientManager`/`PaperClientManager`/`ReidClientManager`/`RagClientManager`/`DefaultPaperImageCorrector`/`OnnxEngineWarmUp`/`AgentProviderFactory` 等 17 个 deeplearning/ONNX/RAG/Agent 运行时文件（2026-12-21 第七批迁入） |
| Agent 执行配置与工具访问策略 | `capability.agent` | `AgentExecutionConfigurer`（组合决策/风险裁决/用户上下文）、`AgentToolAccessPolicy`（`@Bean @ConditionalOnMissingBean`，全局设置 + 身份契约缺失时收紧拒绝）、`BypassableRiskAdjudicator` 契约、`AgentManager`/`AgentRegistry` 与原生能力配置契约（第八/十二/十三批） |
| 协议服务器装配 | `support.configuration.protocol` | `AiProtocolServerConfiguration`：`plugin.protocol.enable=true` 时按 `runtime.protocol_server_enabled` 设置注册 `AiProtocolServerFilter` SPI 列表（已登记到 parent `AutoConfiguration.imports`） |
| 对话网关与聊天核心（第九批） | `capability.chat` | `AiChatGateway`、`DefaultAiChatGateway`（由 `AiCapabilityAutoConfiguration` 装配，按 AI 控制台 runtime 配置解析客户端并支持重试/探测）、`AgentChatClient`（Agent → ChatClient 桥接）、`ExtensibleChatClient`、`ProviderThrottle`、`ChatExecutionResult`、`ChatUsageSupport`、`KnowledgeGraphLlmClient`、`ChatClientResolver`、`DecisionClientResolver` |
| 试卷扫描 / 阅卷管线（第九批） | `support.paper.pipeline.*` | `PaperScanner`、`PaperScanPipeline`、`PaperAiService`、`MarkingBlankRule`、`MarkingSettingService/VO`、`PaperPipelineProperties`、三种提取策略与 `AnswerSimilarity`（原包 11 文件；`PaperAiService` 使用 `RestTemplate` → parent `spring-web` compile） |
| 纯工具、检索采集、流式帧、npm、RPC、Agent 运行时、输入优化（第十一至十四批） | `capability.util`、`capability.search`、`capability.stream`、`capability.protocol`、`capability.generate`、`capability.rpc`、`capability.npm`、`capability.chat`、`capability.agent`、`capability.image`、`capability.input` | `WebSearchService`、`WebPageCollectorService`、`ChatFrameSink`/`PreparedChat`/`SseChatFrameSink`、`GenerateSpiRouter`、`AiImageRecognitionService(Impl)`、`NpmMiddlewareChatClient`/`NpmPluginHostService`/`NpmPluginManagerService`、`ChatMessage`/`ChatContext`/`ChatClientSettings(Resolver)`/`ChatSkillSupport`、`AgentManager`/`AgentRegistry` 及 `AgentMcpConfigurer`/`AgentSkillConfigurer` 契约、`ImageKeywordExtractor`、`AiInputOptimizeService(Impl)`、`StoryStoreService(Impl)`/`ActScript` 与 `capability.util.*`（全部由 `AiCapabilityAutoConfiguration` 以 `@ConditionalOnMissingBean` 装配，契约缺失时降级） |
| 工具 / 市场抽象 | `support.tool.*`、`support.market.*` | `AiTool` 等工具 DTO；`SkillMarketProvider` + `DingdSkillMarketProvider` |
| 模型 DTO | `support.model.*` | 71 个模型/请求/视图 record，`ChatInputCapabilityPolicy`、`AiUsagePageVO` 等 |

## 用法

```java
// 只读目录：拿到默认客户端与已装配清单
@Autowired
private ChatClientCatalog catalog;

ChatClient client = catalog.getDefault();
String answer = client.chatSync("你好");
```

```yaml
plugin:
  ai:
    chat:
      enabled: true
      provider: openai        # 任意已注册的 ChatClient SPI 别名
      base-url: https://api.example.com/v1
      app-key: ${AI_CHAT_APP_KEY}
      model: gpt-4o-mini
```

需要渠道台账、并发准入、用量计费、`/v1/**` 网关或会话/Agent 能力时，引入 api 仓的 `spring-api-support-common-ai-starter`；本模块只保证「有可用对话客户端」。

## 依赖

- `utils-support-common-starter`：`ChatClient` SPI、`ChatClientCatalog` / `TextChatService` 契约、`AggregateChatClient`
- `utils-support-deeplearning-starter`、`utils-support-deeplearning-onnx-starter`、`utils-support-jvector-starter`：视觉/OCR/Paper/Layout/RAG 引擎与 HuggingFace 向量存储（第七批迁入的引擎管理器运行时依赖）
- `spring-boot-autoconfigure`：自动配置与条件装配
- `spring-web`：`PaperAiService` 发送告警 Webhook 使用的 `RestTemplate`（随 starter 传递，单引即可加载）
- `spring-boot-configuration-processor`（provided）：配置元数据
- `spring-support-swagger-starter`（provided）：模型 DTO 上的 `@Schema`（运行时不进传递依赖）

**不依赖**：account、oauth、mybatis、datasource、redis、caffeine、web 容器、actuator。

## 文档

- [docs/MODULE.md](docs/MODULE.md)
- [docs/architecture.md](docs/architecture.md) · [docs/dependencies.md](docs/dependencies.md) · [docs/annotations.md](docs/annotations.md) · [docs/configuration.md](docs/configuration.md) · [docs/beans.md](docs/beans.md)
