模块：spring-support-ai-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-ai-starter｜构建：pom.xml｜最后更新：2026-12-19

## 1. 模块说明

- 一句话定位：AI 能力底座——只装配对话客户端 Bean（聚合 `ChatClient`、只读目录 `ChatClientRegistry`、YAML 配置驱动的客户端），不含渠道、会话、Agent、计费与任何业务表。
- 依赖方向：上游 `utils-support-common-starter`（`ChatClient` SPI、`ChatClientCatalog` / `TextChatService` 契约、`AggregateChatClient`、`GlobalSettingProvider`）+ `spring-boot-autoconfigure`；`spring-support-swagger-starter` 为 `provided`（模型 DTO 上的 `@Schema`）；下游为 api 仓的 AI 业务模块（渠道/会话/网关/计费）与任何只需要「能对话」的宿主。
- 边界：归属本模块的是**客户端装配、只读目录、能力契约、设置分组 SPI 定义（全部 28 个）、设置工具（YAML 覆盖/分组定义/模型 ID）、工具/市场/模型抽象与模型 DTO、以及 `support.configuration.client` 6 个设置/模型解析实现**；不归属渠道台账（`sys_account_channel*`）、会话/Agent 管理、用量计费、网关 `/v1/**` 端点——这些在 `spring-api-support-common-ai-starter`（api 仓）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 单行 `com.chua.starter.ai.capability.config.AiCapabilityAutoConfiguration`（`@ComponentScan("com.chua.starter.ai.capability.setting")` 注册 `AiSettingsYamlProperties` / `GlobalSettingDefinitions`）；SPI 索引 `META-INF/extensions/com.chua.common.support.ai.rag.GlobalSettingProvider`（28 个设置分组，全部在本模块，api 不再有同名索引）与 `META-INF/services/com.chua.starter.ai.support.market.SkillMarketProvider`（1 个市场来源）。
- 协作契约：实现 utils 的 `ChatClientCatalog`（只读目录）；业务侧通过 `ObjectProvider<ChatClientCatalog>` / `ObjectProvider<TextChatService>` 延迟消费，缺失即降级为「AI 不可用」，不阻断宿主启动。持久层/用户身份/模型引擎经 `capability.setting.{GlobalSettingStore,UserSettingStore,UserIdentityProvider}` 与 `capability.model.{ModelParamStore,ModelRegistryAccess}` 契约表达，由 api 的 `support.configuration.adapter.*` 适配器桥接（本模块不依赖 mybatis/redis/deeplearning）。`support.configuration.client.*` 6 个实现带 `@Component`/`@Service`，由 api `AiConfiguration` 的 `@ComponentScan("com.chua.starter.ai.support")` 发现。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| YAML 配置驱动的对话客户端 | 支持 | `AiCapabilityAutoConfiguration#yamlChatClient`；`plugin.ai.chat.enabled=true` 且 `app-key` 非空才创建 |
| 聚合对话客户端（SPI + 容器客户端 failover） | 支持 | `AiCapabilityAutoConfiguration#defaultChatClient`；剔除 `MemoryChatClient`、按实例身份去重 |
| 客户端只读目录（`ChatClientCatalog`） | 支持 | `ChatClientRegistry` 实现 `com.chua.common.support.ai.chat.ChatClientCatalog` |
| 能力契约：全局设置读取 | 支持（契约） | `capability.setting.GlobalSettingReader`（实现由 api 的 `DefaultGlobalSettingReader` 提供） |
| 能力契约：生效模型解析 | 支持（契约） | `capability.model.EffectiveChatModelResolver`（实现由 api 的 `DefaultEffectiveChatModelResolver` 提供） |
| 能力契约：模型 → 客户端解析 | 支持（契约） | `capability.chat.ChatClientResolver`（实现：api 的 `AccountChannelChatClientResolver`；`RagClientManager`、`DefaultEffectiveChatModelResolver` 已消费） |
| 能力契约：用量记录 | 支持（契约） | `capability.usage.UsageRecorder`（实现：api 的 `SysAiUsageRecorderAdapter`，委托 `SysAiUsageService`） |
| 能力契约：设置/身份/模型存储端口 | 支持（契约） | `capability.setting.{GlobalSettingStore,UserSettingStore,UserIdentityProvider}`、`capability.model.{ModelParamStore,ModelRegistryAccess}`（实现：api 的 `support.configuration.adapter.*` 5 个适配器） |
| 设置与模型解析实现（`support.configuration.client`） | 支持 | `DefaultGlobalSettingReader`、`GlobalSettingInitializer`、`DefaultEffectiveChatModelResolver`、`OnnxModelParamService`、`ExternalModelSupport`、`ModelParamBridge` 已迁入本模块（`@Component`/`@Service`）；`ModelParamBridge` 改为依赖 `ModelParamStore` 契约的实例 Bean |
| 能力侧校验异常 | 支持 | `capability.error.AiCapabilityException`（`INVALID_PARAM`/`NOT_IMPLEMENTED`，由业务侧 advice 翻译成信封） |
| 设置分组 SPI 定义（`GlobalSettingProvider`） | 支持 | `capability.setting.provider.*GlobalSettingProvider`（全部 28 个分组：agent/asr/bot/channel_probe/compose/detect/face/generate/global/health/image/image_search/input/input_suggest/layout/marking/memory/ocr/paper/platform/rag/runtime/search/security/session/sim/timewheel/tts），`META-INF/extensions/...GlobalSettingProvider` 28 行索引全在本模块 |
| 设置工具（YAML 覆盖 / 分组定义缓存 / 模型 ID） | 支持 | `capability.setting.AiSettingsYamlProperties`（`@Component`，扫 `plugin.ai.settings.*`）、`capability.setting.GlobalSettingDefinitions`（`@Component`，SPI 分组定义缓存）、`capability.model.ModelIds`（模型名归一化静态工具） |
| 流式等待上限应用 | 支持 | `support.configuration.session.StreamTimeoutApplier`（`@Component`，`InitializingBean`，读 `GlobalSettingReader` 后设置 `FailoverTimeouts`；由 api 的 `@ComponentScan("com.chua.starter.ai.support")` 发现） |
| 工具抽象 | 支持 | `support.tool.{AiTool,AiToolCall,AiToolResult}` |
| 技能市场抽象与默认来源 | 支持 | `support.market.{SkillMarketProvider,SkillMarketEntry,DingdSkillMarketProvider}`（`META-INF/services/...SkillMarketProvider` 随迁） |
| 模型 DTO / 请求响应视图（`model`） | 支持 | `support.model.*`（71 个 record/类，含 `vo.AiUsagePageVO`；已去掉对 MyBatis-Plus `IPage` 的依赖） |
| SPI 抽象与内置纯实现（`spi`） | 支持 | `support.spi.*` 9 个接口 + `spi.impl` 7 个纯实现（`PluginMarketSourceProvider` 5 个市场源、`FileSystemSkillOfflineProvider`、`RuleMemoryExtractor`）；api 侧 6 个依赖业务/三方模块的实现改放 `support.provider`（`DbMcpOfflineProvider`、`DbRoleOfflineProvider`、`ModelMemoryExtractor`、`DatasearchPluginOfflineProvider`、`MagpieChatClient`、`WorkBuddyChatClient`） |
| 渠道/模型/凭据解析 | 不支持（归 api 业务） | 渠道台账与凭据在 `spring-api-support-common-ai-starter`，本模块不读写表 |
| 会话 / Agent / 工作区 / 用量计费 | 不支持（归 api 业务） | 同上 |
| 网关协议端点（`/v1/**`） | 不支持（归 api 业务） | 端点需要 AppKey 闸门与计费，属业务 |
| Redis / Caffeine / 缓存 | 不支持（设计排除） | 本模块 POM 无缓存依赖；业务侧按需用 utils `KvEngine` |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| `com.chua.common.support.ai.chat.ChatClient` | 各供应商别名（`openai` 等） | 由 utils 各供应商 starter 提供 | utils-support-* | 支持（消费） | `ServiceProvider.of(ChatClient.class).collect()` 收集并聚合；本模块不新增实现 |
| `com.chua.common.support.ai.chat.ChatClientCatalog` | - | `ChatClientRegistry` | spring-support-ai-starter | 支持（提供） | 直接实现该接口，作为只读目录注册为 Spring Bean |
| `com.chua.starter.ai.support.spi.PluginMarketSourceProvider` | `open-vsx` / `vscode-marketplace` / `github-plugins` / `clawhub-plugins` / `skillhub-plugins` | `OpenVsxPluginMarketSourceProvider` 等 5 个 | spring-support-ai-starter | 支持（提供） | `META-INF/extensions/...PluginMarketSourceProvider` + `META-INF/services/...PluginMarketSourceProvider` 索引（随 `spi` 包迁入） |
| `com.chua.starter.ai.support.spi.SkillOfflineProvider` | `filesystem` | `FileSystemSkillOfflineProvider` | spring-support-ai-starter | 支持（提供） | `META-INF/services/...SkillOfflineProvider` 索引 |
| `com.chua.starter.ai.support.spi.MemoryExtractor` | - | `RuleMemoryExtractor`（Spring `@Component`） | spring-support-ai-starter | 支持（提供） | 由 api `AiConfiguration` 的 `@ComponentScan("com.chua.starter.ai.support")` 发现；`ModelMemoryExtractor` 在 api `support.provider` |
| `com.chua.starter.ai.support.spi.{McpOfflineProvider,RoleOfflineProvider,PluginOfflineProvider}` | - | 纯接口（父模块） | spring-support-ai-starter | 支持（契约） | 实现（DB/数据检索版）在 api `support.provider`，作为 Spring Bean 注入 |

## 4. 任务：已完成

- ~~新建 AI 能力底座模块并从 api 迁移对话客户端装配~~（2026-12-18，证据：`ChatClientRegistry` 与 `AiChatProperties` 迁入本模块、`AiCapabilityAutoConfiguration` 提供 3 个 Bean；api 侧 `AiConfiguration` 删除同名 Bean 并改为消费；`mvn -o -q -pl spring-support-ai-starter install` **EXIT=0**；`spring-api-support-common-ai-starter` `mvn -o -q compile` **EXIT=0**）
- ~~契约下沉 `ChatClientCatalog` / `TextChatService` 到 utils~~（2026-12-18，证据：`com.chua.common.support.ai.chat` 新增两个契约，common-starter 旧包删除，8 处引用改包；`utils-support-common-starter install` **EXIT=0**、parent 与 api 相关模块 `compile` **EXIT=0**）
- ~~整包迁移设置分组、工具/市场抽象、模型 DTO（88 个文件）~~（2026-12-19，证据：`configuration/{asr,bot,compose,detect,marking,memory,platform,session,sim,tts}`、`tool`、`market`、`model` 整包迁入、包名不变；`AiUsagePageVO.of` 改签名去掉 `IPage` 并同步 `UsageController` 两处；`StreamTimeoutApplier` 改实现 `InitializingBean` 去掉 `jakarta.annotation`；`GlobalSettingProvider` 索引 10 行拆到本模块、`SkillMarketProvider` services 索引随迁；POM 增 `spring-support-swagger-starter` provided；`spring-support-ai-starter install` EXIT=0、`common-ai clean compile`/`test-compile` EXIT=0、`system` 下游 compile EXIT=0）
- ~~剥离 `spi` 的 6 个 api/业务/三方依赖实现并迁移 SPI 抽象与纯实现（16 个文件）~~（2026-12-19，证据：`DbMcpOfflineProvider`/`DbRoleOfflineProvider`/`ModelMemoryExtractor` + 编译暴露的 `DatasearchPluginOfflineProvider`/`MagpieChatClient`/`WorkBuddyChatClient` 移到 api 新包 `com.chua.starter.ai.support.provider`；`support.spi.*`（9 接口 + 7 纯实现）迁入本模块；`PluginMarketSourceProvider` 的 extensions/services 索引与 `SkillOfflineProvider` services 索引随迁；api `ChatClient` 索引中 `workbuddy`/`magpie` 行改指 `support.provider`；parent compile/install EXIT=0、api `clean compile`/`test-compile` EXIT=0）
- ~~收齐 28 个 `GlobalSettingProvider` 到 `capability.setting.provider` 并下沉 3 个设置工具~~（2026-12-19，证据：18 个 provider 从 api、10 个从旧 `support.configuration.*` 一并迁到 `com.chua.starter.ai.capability.setting.provider`；`AiSettingsYamlProperties`/`GlobalSettingDefinitions` → `capability.setting`、`ModelIds` → `capability.model`；FQN/import 全仓替换 55 处（备份 `temp/ai-settings-backup/202612190500`）；api 的 `GlobalSettingProvider` 索引删除、parent 索引合并为 28 行；`AiCapabilityAutoConfiguration` 加 `@ComponentScan("com.chua.starter.ai.capability.setting")`；parent clean compile/install EXIT=0、api `clean compile`/`test-compile` EXIT=0、`common-system`/`system-starter` compile EXIT=0；运行时探针 `temp/ai-probe/AiCapabilityProbe`：`collectDistinct()=28` 分组 28 个齐全，`AiCapabilityAutoConfiguration` 上下文启动成功且 `aiSettingsYamlProperties`/`globalSettingDefinitions`/`chatClientRegistry` Bean 存在）
- ~~下沉 `support.configuration.client` 6 个设置/模型解析实现（去掉 deeplearning/持久层直接依赖）~~（2026-12-19，证据：`DefaultEffectiveChatModelResolver`、`DefaultGlobalSettingReader`、`GlobalSettingInitializer`、`OnnxModelParamService`、`ExternalModelSupport`、`ModelParamBridge` 从 api 迁入 parent 同包 `com.chua.starter.ai.support.configuration.client`；新增 5 个能力契约 `GlobalSettingStore`/`UserSettingStore`/`UserIdentityProvider`（`capability.setting`）与 `ModelParamStore`/`ModelRegistryAccess`（`capability.model`）；api 新增 `support.configuration.adapter.*` 5 个适配器桥接 `SysAiGlobalSettingService`/`SysAiUserSettingService`/`AiUserContext`/`ModelParams`/`ModelRegistry`，`ModelParamBridge` 实例 Bean 注入到 face/layout/image/ocr 5 个管理器，`RagAutoConfiguration` 改注入 `GlobalSettingStore`；parent `clean install` EXIT=0、api `common-ai clean test-compile` EXIT=0；parent dependency:tree 无 account/oauth/mybatis/redis/tomcat 编译依赖；运行时探针 `temp/ai-probe2/AiClientContractProbe` **45/45 PASS**）

## 5. 任务：进行中

- 账号/渠道解耦后的业务整批搬迁（2026-12-18 开始）：把 api `common-ai` 里仍属「能力」且未沾业务的文件继续搬入本模块。
  - 2026-12-19 已搬：`configuration/{asr,bot,compose,detect,marking,memory,platform,session,sim,tts}`、`tool`、`market`、`model`（88 文件）；`spi`（9 接口 + 7 纯实现）；28 个 `GlobalSettingProvider` + 3 个设置工具（`AiSettingsYamlProperties`、`GlobalSettingDefinitions`、`ModelIds`）；`support.configuration.client` 6 个实现（新契约与 api 适配器同步）；4 契约就位（`GlobalSettingReader`、`EffectiveChatModelResolver`、`ChatClientResolver`、`UsageRecorder`）及 api 适配器（`AccountChannelChatClientResolver`、`SysAiUsageRecorderAdapter`）已完成。
  - 剩余未搬（因直接依赖 api/业务或重库，整包留 api）：`configuration/{cache,onnx,audio,image,layout,reid,generate,search,timewheel,limit,usage,rag,...}`；`rpc`（依赖 deeplearning）；`npm`（依赖 controller/manage）；`configuration/core`（`AiConfiguration` 编排 Agent/业务，`AiWebMvcConverterConfiguration` 依赖 MVC）。

## 6. 任务：未完成

- `configuration/core` 的 `AiAsyncConfiguration`/`AiProperties` 同样被同包 `AiConfiguration` 牵连。
- api 侧 `support.provider` 的 6 个实现（DB/数据检索/渠道客户端）是否有可拆分下沉的，待评估（`MagpieChatClient` 可考虑并入 `utils-support-openai-starter`）。
- 功能矩阵运行时结论已做 parent 最小上下文探针（28 分组 + 3 Bean + 6 实现 + 5 适配器 45/45），仍需真实业务宿主复验（`ChatClient` Bean 与 `ChatClientCatalog` 在 194/宿主装配下可注入）。
- `spring-support-common-starter` 的 `MdcHandlerFilter` 等历史寄宿类与本次无关，未处理。

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`AiCapabilityAutoConfiguration`（`yamlChatClient` / `chatClientRegistry` / `defaultChatClient`，`@ComponentScan("com.chua.starter.ai.capability.setting")`）、`ChatClientRegistry`（`ChatClientCatalog` 实现）、`AiChatProperties`（`plugin.ai.chat.*`）；迁入的能力包：`capability.setting.AiSettingsYamlProperties` / `GlobalSettingDefinitions`、`capability.model.ModelIds`、`capability.setting.provider.*GlobalSettingProvider`（28 个，`META-INF/extensions/...GlobalSettingProvider` 索引全在本模块）、`support.configuration.session.StreamTimeoutApplier`、`support.configuration.client.*`（6 个设置/模型解析实现）、`support.tool.*`、`support.market.*`（`META-INF/services` 索引）、`support.model.*`（含 `ChatInputCapabilityPolicy`、`vo.AiUsagePageVO`）、`support.spi.*` + `spi.impl`（`PluginMarketSourceProvider` 5 实现、`FileSystemSkillOfflineProvider`、`RuleMemoryExtractor`，扩展索引在 `META-INF/extensions` / `META-INF/services`）。
- **`configuration.client` 拆分口径（2026-12-19）**：6 个实现全部下沉 parent 且保留原包 `com.chua.starter.ai.support.configuration.client`（api `@ComponentScan("com.chua.starter.ai.support")` 扫描）；`ModelParamBridge` 由静态工具改为 `@Component` 实例 Bean（`bridge` / `bridgeDevice` / `bridgeThreshold`），api 的 `FaceClientManager` / `LayoutClientManager` / `ImageRecognitionClientManager` / `ColorizeClientManager` / `OcrClientManager` 注入调用；持久层/身份/推理引擎经 parent 契约解耦（`GlobalSettingStore`、`UserSettingStore`、`UserIdentityProvider`、`ModelParamStore`、`ModelRegistryAccess`），api 适配器在 `com.chua.starter.ai.support.configuration.adapter`（`GlobalSettingStoreAdapter`、`UserSettingStoreAdapter`、`UserIdentityProviderAdapter`、`ModelParamStoreAdapter`、`ModelRegistryAccessAdapter`），禁止把 mybatis/deeplearning 依赖带回 parent。
- **`spi` 拆分口径**：parent 只放 SPI 接口与不依赖业务/重三方库的纯实现；api 侧依赖 DB/数据检索/渠道客户端的 6 个实现放在新包 `com.chua.starter.ai.support.provider`（`DbMcpOfflineProvider`、`DbRoleOfflineProvider`、`ModelMemoryExtractor`、`DatasearchPluginOfflineProvider`、`MagpieChatClient`、`WorkBuddyChatClient`）；api 的 `ChatClient` 索引里 `workbuddy`/`magpie` 两行改成指向 `support.provider`（不再有 `spi.impl`），其余 `spi.impl` 索引行随实现一起在 parent。
- 当前有效口径：**parent = 能力（Bean / 契约 / 设置定义 / DTO），api = 业务**。迁入的 `support.*` 原包名保留（api 引用不需改）；搬来后改包的（`capability.setting.*`、`capability.model.ModelIds`、`capability.setting.provider.*`）api 侧 import/FQN 已同步改。AI 业务（渠道 `sys_account_channel*`、会话、Agent、网关、计费）仍全部在 `spring-api-support-common-ai-starter`，本模块不得反向依赖它。
- 依赖：`utils-support-common-starter`、`spring-boot-autoconfigure`、`spring-boot-configuration-processor`（provided）、`spring-support-swagger-starter`（provided，`@Schema`）。不要把 account/oauth/mybatis/datasource/cache/redis/webmvc 带进来。
- 易踩坑：
  - `support.configuration.client.*` 6 个实现依赖 parent 新契约，宿主/探针必须提供 `support.configuration.adapter.*` 适配器，否则 `DefaultGlobalSettingReader` 等注入失败；它们包名仍在 `com.chua.starter.ai.support`，由 api 的 `@ComponentScan` 扫到，本模块自己的 `AiCapabilityAutoConfiguration` 不扫描 `support.*`。
  - `ModelParamBridge` 已不是静态工具：api 侧调用必须注入 Bean（5 个 ClientManager 已改），不要再写 `ModelParamBridge.bridge(...)` 静态调用。
  - `AiSettingsYamlProperties` / `GlobalSettingDefinitions` 是 `@Component`，靠本模块 `AiCapabilityAutoConfiguration` 的 `@ComponentScan("com.chua.starter.ai.capability.setting")` 注册；漏加则 api 的 `DefaultGlobalSettingReader` 注入失败启动不了（组件扫描只扫 `com.chua.starter.ai.capability.setting`，不含自身自动配置类所在 `config` 包，避免重复扫描）。
  - `support.configuration.session.StreamTimeoutApplier` 仍是 `@Component`，由 api 侧 `AiConfiguration` 的 `@ComponentScan("com.chua.starter.ai.support")` 扫到（同包名跨 jar 可发现）；本模块不做 `com.chua.starter.ai.support` 的扫描，**单引 parent 模块（无 api）时它不会被注册**（其依赖的 `GlobalSettingReader` 实现本就在 api）。
  - `GlobalSettingProvider` 只有一份索引：parent `META-INF/extensions/...GlobalSettingProvider`（28 行，new package）；api 侧同名文件已删除。新增 provider 时必须放 `capability.setting.provider` 或 `support.configuration.*` 并在 parent 索引登记；`ServiceProvider.collect()` 对别名重复注册会返回重复项（实测 36 项 / `collectDistinct()` 28 项），分组数按 `collectDistinct()` 或 group 去重断言。
  - `spi` 的迁移踩坑：`MagpieChatClient`/`WorkBuddyChatClient`/`DatasearchPluginOfflineProvider` 分别依赖 `utils-support-openai-starter`、`spring-support-common-starter`、`utils-support-datasearch-starter`，不能进 parent（依赖预算），已和 3 个 DB 实现一起放 api `support.provider`；`WorkBuddyChatClient` 在 api 的 `ChatClient` 索引里改 FQN。
  - `AiUsagePageVO` 已不依赖 MyBatis-Plus 的 `IPage`（`of(records,total,page,pageSize)`），api 侧 `UsageController` 改为传分页字段。
  - `defaultChatClient` 带 `@ConditionalOnMissingBean(ChatClient)`，业务侧若自己声明 `ChatClient` Bean，聚合客户端不会创建；`yamlChatClient` 必须声明在它之前（同文件顺序已保证）。
  - 跳过 `MemoryChatClient` 是刻意的：它永远成功返回固定文案，聚合时会遮蔽真实供应商。
  - 一个实现都发现不到时 `defaultChatClient` 返回 null，宿主侧必须按「未配置可用 AI 客户端」报错，不能当成可用。
  - `mvn compile` 不能证明搬迁后旧类清干净：api 模块必须 `clean compile`（旧 `target/classes` 里的 `AiUsagePageVO` 会遮蔽父模块新版本，报 `找不到符号 of(List,long,long,long)`）。并发会话同时 `mvn install` 同一 jar 会写出损坏的 `invalid LOC header`，重装即可。
- 最近一次大任务结论（2026-12-19）：契约（`GlobalSettingReader`/`EffectiveChatModelResolver`/`ChatClientResolver`/`UsageRecorder` + 新增 `GlobalSettingStore`/`UserSettingStore`/`UserIdentityProvider`/`ModelParamStore`/`ModelRegistryAccess`）与设置分组、工具/市场抽象、71 个模型 DTO、`support.configuration.client` 6 个实现已归 parent；api 提供 `support.configuration.adapter.*` 5 个适配器，`RagClientManager`/`DefaultEffectiveChatModelResolver` 改走 `ChatClientResolver`，用量由 `SysAiUsageRecorderAdapter` 实现 `UsageRecorder`；运行时探针 `temp/ai-probe2/AiClientContractProbe` 45/45 PASS。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
