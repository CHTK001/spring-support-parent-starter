模块：spring-support-ai-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-ai-starter｜构建：pom.xml｜最后更新：2026-12-18

## 1. 模块说明

- 一句话定位：AI 能力底座——只装配对话客户端 Bean（聚合 `ChatClient`、只读目录 `ChatClientRegistry`、YAML 配置驱动的客户端），不含渠道、会话、Agent、计费与任何业务表。
- 依赖方向：上游 `utils-support-common-starter`（`ChatClient` SPI、`ChatClientCatalog` / `TextChatService` 契约、`AggregateChatClient`）+ `spring-boot-autoconfigure`；下游为 api 仓的 AI 业务模块（渠道/会话/网关/计费）与任何只需要「能对话」的宿主。
- 边界：归属本模块的是**客户端装配与只读目录**；不归属渠道台账（`sys_account_channel*`）、会话/Agent 管理、用量计费、网关 `/v1/**` 端点——这些在 `spring-api-support-common-ai-starter`（api 仓）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 单行 `com.chua.starter.ai.capability.config.AiCapabilityAutoConfiguration`。
- 协作契约：实现 utils 的 `ChatClientCatalog`（只读目录）；业务侧通过 `ObjectProvider<ChatClientCatalog>` / `ObjectProvider<TextChatService>` 延迟消费，缺失即降级为「AI 不可用」，不阻断宿主启动。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| YAML 配置驱动的对话客户端 | 支持 | `AiCapabilityAutoConfiguration#yamlChatClient`；`plugin.ai.chat.enabled=true` 且 `app-key` 非空才创建 |
| 聚合对话客户端（SPI + 容器客户端 failover） | 支持 | `AiCapabilityAutoConfiguration#defaultChatClient`；剔除 `MemoryChatClient`、按实例身份去重 |
| 客户端只读目录（`ChatClientCatalog`） | 支持 | `ChatClientRegistry` 实现 `com.chua.common.support.ai.chat.ChatClientCatalog` |
| 渠道/模型/凭据解析 | 不支持（归 api 业务） | 渠道台账与凭据在 `spring-api-support-common-ai-starter`，本模块不读写表 |
| 会话 / Agent / 工作区 / 用量计费 | 不支持（归 api 业务） | 同上 |
| 网关协议端点（`/v1/**`） | 不支持（归 api 业务） | 端点需要 AppKey 闸门与计费，属业务 |
| Redis / Caffeine / 缓存 | 不支持（设计排除） | 本模块 POM 无缓存依赖；业务侧按需用 utils `KvEngine` |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| `com.chua.common.support.ai.chat.ChatClient` | 各供应商别名（`openai` 等） | 由 utils 各供应商 starter 提供 | utils-support-* | 支持（消费） | `ServiceProvider.of(ChatClient.class).collect()` 收集并聚合；本模块不新增实现 |
| `com.chua.common.support.ai.chat.ChatClientCatalog` | - | `ChatClientRegistry` | spring-support-ai-starter | 支持（提供） | 直接实现该接口，作为只读目录注册为 Spring Bean |

## 4. 任务：已完成

- ~~新建 AI 能力底座模块并从 api 迁移对话客户端装配~~（2026-12-18，证据：`ChatClientRegistry` 与 `AiChatProperties` 迁入本模块、`AiCapabilityAutoConfiguration` 提供 3 个 Bean；api 侧 `AiConfiguration` 删除同名 Bean 并改为消费；`mvn -o -q -pl spring-support-ai-starter install` **EXIT=0**；`spring-api-support-common-ai-starter` `mvn -o -q compile` **EXIT=0**）
- ~~契约下沉 `ChatClientCatalog` / `TextChatService` 到 utils~~（2026-12-18，证据：`com.chua.common.support.ai.chat` 新增两个契约，common-starter 旧包删除，8 处引用改包；`utils-support-common-starter install` **EXIT=0**、parent 与 api 相关模块 `compile` **EXIT=0**）

## 5. 任务：进行中

- 账号/渠道解耦后的业务整批搬迁（2026-12-18 开始）：把 api `common-ai` 里真正的「能力」包（`configuration/core` 的其余 Bean、`configuration/protocol`、`model`、`spi`、`tool`、`market`、`rpc`、`npm`）按**整包**搬入本模块；前置：先完成 `ChatClientResolver` / `UsageRecorder` / `GlobalSettingReader` / `EffectiveChatModelResolver` 四个契约（api 侧提供实现）。

## 6. 任务：未完成

- 功能矩阵运行时结论需真实宿主复验（原因：当前只有 `mvn compile` 证据；前置：接一个真实宿主验证 `ChatClient` Bean 与 `ChatClientCatalog` 可注入）。
- `spring-support-common-starter` 的 `MdcHandlerFilter` 等历史寄宿类与本次无关，未处理。

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`AiCapabilityAutoConfiguration`（`yamlChatClient` / `chatClientRegistry` / `defaultChatClient`）、`ChatClientRegistry`（`ChatClientCatalog` 实现）、`AiChatProperties`（`plugin.ai.chat.*`）。
- 当前有效口径：**parent = 能力（Bean），api = 业务**。AI 业务（渠道 `sys_account_channel*`、会话、Agent、网关、计费）仍全部在 `spring-api-support-common-ai-starter`，本模块不得反向依赖它。
- 易踩坑：
  - `defaultChatClient` 带 `@ConditionalOnMissingBean(ChatClient)`，业务侧若自己声明 `ChatClient` Bean，聚合客户端不会创建；`yamlChatClient` 必须声明在它之前（同文件顺序已保证）。
  - 跳过 `MemoryChatClient` 是刻意的：它永远成功返回固定文案，聚合时会遮蔽真实供应商。
  - 一个实现都发现不到时 `defaultChatClient` 返回 null，宿主侧必须按「未配置可用 AI 客户端」报错，不能当成可用。
- 最近一次大任务结论：契约已下沉 utils（`ChatClientCatalog` / `TextChatService`），parent 侧只剩 utils + autoconfigure 两个依赖；api 侧 `Spring` 装配改为消费 parent 的 Bean。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
