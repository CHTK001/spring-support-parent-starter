# AGENTS.md — spring-support-parent-starter

> **模块边界与依赖铁律：[`../规则.md`](../规则.md)（`D:\ch\project\规则.md`），动手前必须先读并遵守。违反 R1/R2 = S0 严重 bug。**
> 全局规则：`C:\Users\Administrator\.config\opencode\AGENTS.md`；源码编辑红线：`C:\Users\Administrator\.agents\GLOBAL-SOURCE-EDITING-RULES.md`。

## 本仓库定位

后端通用能力 starter 集合（`spring-support-*-starter`）。每个 starter 是一套**独立、功能完整**的能力，被依赖即带入完整功能；API 公共业务整体归 `spring-api-support-common-parent`。

## 三条铁律（摘要，全文以 `规则.md` 为准）

1. **R1 禁止业务穿插**：A 依赖 B，A 里不得再实现 B 的业务。判定：把 B 的 jar 删掉，A 里还有没有 B 的业务代码？有 → 违规。
2. **R2 禁止穿透持久层**：不得 `import` 其它业务模块的 `*.mapper`，不得直接读写别人的表；读走查询接口，写走命令接口。共享契约放 `spring-support-common-starter` 或更底层。
3. **R3 搬接口 ≠ 搬业务**：业务 = 规则判定 + 约束 + 级联 + 事务边界 + 事件发布 + 编排。

## 分层方向

`spring-support-api-*` → `spring-support-parent` → `utils-*`。优先复用底层工具；底层缺能力就下沉扩展，不在上层重造（重复实现 = S0）。

## 模块归属与合并（2026-12-01 用户最新定版）

- **本条覆盖旧拆分与归属口径**：`eduai / monitor / server / device / account / message / payment / ai` 的完整业务位于 API 仓 `spring-api-support-common-parent`，坐标统一为 `spring-api-support-common-<domain>-starter`。account、server 不再留本仓；依赖 account 的完整 AI 业务同步上移，禁止本仓反向依赖 API。
- **docker 归本仓且不反向依赖 API（2026-12-02 定版）**：`spring-support-docker-starter` 自带主机上下文契约（`DockerHostContext` / `DockerHostContextCodec`）、通道判定与 Engine API 客户端；主机地址/端口/凭据由 API 层主机台账签发为短时加密令牌，Docker 接口经 `X-Docker-Host-Token` 携带并自行解密，因此本仓不新增任何 API 依赖。API 层以 `provided` 引用本模块（必要功能），其签发器与 `DockerHostLedger` 实现在 `@ConditionalOnClass` 下注册、缺失降级。SSH 会话装配统一下沉到 `utils-support-ssh-starter` 的 `SshSessions`。
- **服务器 MCP 资产适配同步上移**：工具适配已并入 `spring-api-support-common-server-starter`（不再保留 server-mcp 独立坐标），消费 common-server 的业务契约；通用传输与工具契约仍由本仓 `spring-support-mcp-starter` 提供。
- **四个桥接模块合并核心**：server-job 并入 common-server，socket-discovery 并入 `spring-support-socket-starter`，ai-actuator 并入 common-ai，account-socket 并入 common-account。不再保留独立模块坐标、安装步骤或重复自动配置；Java 包名与 SPI/自动配置 FQN 保持不变。
- **应用壳与重复模块**：删除 `spring-support-ai-application-starter`，本仓不保留该 AI 部署入口；monitor-core 已并入 common-monitor，不恢复独立模块或重复监控实现。`spring-support-datasearch-starter` 有真实公共数据 API 与 credit SPI，保留且不得按名称相近误删。
- **禁止把一套业务拆成「核心 + 扩展」两个 starter（2026-12-01 用户定版）**：排期、告警、自检等属于该业务自身的规则，随业务模块提供；反例 `spring-support-collect-starter` + `spring-support-collect-job-starter`（后者依赖前者又实现前者的排期/告警），已合并进 `spring-support-collect-starter`（Java 包名 `com.chua.starter.collectjob` 不变）。可独立成模块的只有：SPI/协议实现矩阵（socket 传输、tunnel 提供方、deeplearning 引擎、apm 后端、ffmpeg/webview 实现）与真实可选桥接；同一业务不得再出现第二个坐标。**该合并 2026-12-11 才真正落地**：6 个类（`CollectJobAutoConfiguration` / `JobFlowSchedulePort` / `CollectFlowJobHandler` / `CollectSelfCheckJob` / 两个 `notify` 实现）搬进 `collect-starter` 的 `com.chua.starter.collectjob`，孤儿坐标与本地仓旧 jar 已删除；此前 `collect-starter` 的 `AutoConfiguration.imports` 已指向这些类但源码不在本模块，`clean` 重建会丢掉它们（Boot 静默跳过 → 排期/自检/告警整块失效）。
- **`spring-support-mybatis-datasource-starter` 已并入 `spring-support-mybatis-starter`（2026-12-11 收尾）**：Mapper 级 `@DS` 切库与物化 SQL 路由归 `com.chua.starter.mybatis.datasource`（`MapperDataSourceInterceptor` / `MaterializedSqlInterceptor` / `MybatisDatasourceAutoConfiguration`），`spring-support-datasource-starter` 由 mybatis-starter 直接声明，父 POM 不再登记该模块坐标，本地仓同名旧 jar 已删除。**半个合并的判别**：`AutoConfiguration.imports` 出现本模块 jar 内不存在的类名时，Spring Boot 会静默过滤该自动配置（不报错），Mapper 切库与物化路由整块失效——搬类/改依赖后必须核对 jar 内 class 与 imports 一致。
- **`spring-support-bundle-starter` → `spring-support-osgi-bundle-starter`（2026-12-11 收尾）**：2026-12-08 的 sync 只改了父 POM 的 `<module>` 与 `dependencyManagement`，源码没跟着搬，新旧两个目录并存——新坐标模块 `src` 为空（只剩陈旧 `target/classes`），旧坐标不在 reactor 里、零消费方。现已把 3 个类（`BundleAutoConfiguration` / `BundleProperties` / `BundleManagerService`，包 `com.chua.starter.bundle` 不变）、两份 `META-INF` 资源与 README 归位到新坐标，旧目录与本地仓旧 jar 删除；`mvn -o clean install` EXIT=0，jar 内 class 与 imports / metadata 齐全。

## 渠道管理口径（跨仓库硬约束）

- 渠道管理**整体**属于 `spring-api-support-common-account-starter`：表、实体、Mapper、渠道/模型/连接 CRUD、判重、级联、克隆、排序、归属隔离、凭据、模型开关、管理 API。
- `spring-api-support-common-ai-starter` 只是 `FreeChatClient` 的消费方：路由、探针、指标（`sys_ai_provider_metric`）、路由组、ONNX、协议探测属于 ai。
- 硬指标必须为 0：ai 引 `account.channel.mapper` / ai 写 `sys_account_channel*` / account 引 `com.chua.starter.ai.*`。
- 方向唯一 `account ← ai`，通过 `ChannelCatalogChangedEvent` 单向通知。
- **决策渠道（JEV / System one）归 account 供给**：渠道可用性、决策协议（`decision_protocol`）、模型（`decision_model`）、超时（`decision_timeout_millis`）与凭据由 `AccountChannelDecisionClientService` 统一读取并创建 `DecisionsClient`；ai 的 `DecisionClientRegistry` 只做委托，不得再自行拼装 `DecisionsSetting` 或读取渠道表。通用裁决与决策工具（`DecisionsAgentRiskAdjudicator` / `DecisionsAgentTool` / `AgentDecisionConfig`）留在 utils common；Agent 运行时不支持决策能力时 `decisionConfig(...)` 必须显式拒绝启用，不得静默忽略。
- 免登录生成类渠道（`image-*` / `video-*` / `model3d-*`）的能力由 common-starter 的 `KeylessMediaChannel` 契约声明。免登录生成模型（出图 flux / turbo、视频 doubao-video / qwen-video 等）由 account 模块启动时物化进 `sys_account_channel_model`（`KeylessGenerateModelMaterializer`，挂 `free-channel` 聚合渠道行下，capabilities 按渠道声明的任务类型标注）；生成目录（`/v2/ai/generate/models`）以库行为唯一来源，管理员在模型管理里启停即生效。ai 侧不得为它们补库或写渠道表；`GenerateClientResolver` 仅对「库里还没有行」的旧库保留 `free-channel` 兜底（出图 / 视频同口径），已有行的模型停用即拒。

## 发现服务优先（2026-11-28 定版）

- **地址解析只有一份实现**：`spring-support-discovery-starter` 的 `DiscoveryAddressResolver`（`discovery://<服务名>` 或裸服务名 → 发现中心实例地址列表；解析不到回落配置值，5 秒缓存，静态入口供 SPI 创建的实现取用）。其它模块不得再写第二套解析（R4）。
- **oauth**：`plugin.oauth.address` / `login-address` 支持 `discovery://<服务名>`／裸服务名（`AbstractProtocol#selectUrl`、`HtmlAdviceResolver` 两处消费）；未装配发现能力时与静态地址行为一致，认证服务端仍可独立配置。
- **sync**：已内建 `plugin.sync.client.discovery-name` / `scatter-id` 寻址；租户模块的 `client.discovery-name` 会串联到这里，`server-host` 允许写 `discovery://<服务名>`。
- **不装即降级**：发现未启用时 `DiscoveryConfiguration` 仍注册默认 `DiscoveryService`，解析器查不到实例就返回配置原值，不得因为发现中心抖动让鉴权/同步整体不可用。

## Swagger 注解收敛（2026-11-28 定版）

- `io.swagger.core.v3:swagger-annotations`（v3）与 `io.swagger:swagger-annotations`（v1 兼容）**只在 `spring-support-swagger-starter` 声明**，版本只在根 POM `<dependencyManagement>` 单源管理（`swagger.annotations.v3.version` / `swagger.annotations.v2.version`），任何模块不得写 inline `<version>`。
- 业务 / 库模块需要 `@Tag` / `@Operation` / `@Schema` 时，声明 `spring-support-swagger-starter` + `<scope>provided</scope>`：注解编译期可见，knife4j 与 springdoc 不随之传染给宿主（`mvn dependency:tree` 可验证整棵子树都是 provided）。
- **唯一例外 `spring-support-common-starter`**：swagger-starter 以 provided 依赖 common（`Knife4jConfiguration` 需要 `ServiceInfoContributor` / `ServiceInfoRegistry`），反向声明会构成 Maven 环（各 scope 一律拒绝），故 common 保留对注解制品的直接 `provided` 声明；解开该环的正路是把这两个 serviceinfo 类下沉到 utils 层。
- 部署壳 / 宿主用 `compile` 声明 `spring-support-swagger-starter` 才会带 knife4j 运行时（monitor-starter 即如此）；壳已由业务模块传递获得时不要重复声明（R7）。
- **按当前模块形态判定**：库模块统一 `provided`，自带启动类的部署宿主才用 `compile`；迁移后的 common-ai / common-account / common-server 是公共业务库，不沿用历史独立宿主身份。`--include=pom.xml` 全仓 grep 只允许注解制品命中根 POM 的 `dependencyManagement`、common-starter 的例外声明、以及 `spring-support-swagger-starter` 自身（v3 与 v1 兼容注解的唯一提供者）。

## 依赖即带入（R5）

新增 `xxx-starter` 依赖前，先确认对方的 `AutoConfiguration` 会往本服务塞什么 Controller / 定时任务 / 表迁移，是否真的需要。

## 依赖声明与鉴权契约（2026-11-28 定版）

- **只声明源码直接使用的依赖**：以 import、注解、SPI 索引、自动配置和构造签名为证据；`dependency:tree` 只能辅助判断传递重复，不能证明编译通过。
- **直接 `import com.chua.starter.common.*` 就直声明 `spring-support-common-starter`，哪怕它已由业务模块传递带入**（2026-11-29 定版，`mail-starter` 同口径）：底层依赖一旦被上游模块收回，靠传递的模块立刻编译失败。出现该包前缀的 import 就说明漏声明，必须补而不是靠「上游已带入」解释。
- **例外：`com.chua.starter.common.support.*` 子包寄宿在 `spring-support-logger-starter`**（`ServiceInfoContributor`、`ModuleLog` 等约 44 个类，见 `../规则.md` §8.2）。只 import `...common.support.*` 的模块直声明 logger-starter 即可，不必补 common-starter——2026-11-30 实证：`sync-starter` 只引这两个类，删掉 common-starter 后它的 runtime classpath 确无 common（`dependency:build-classpath` 只有 logger + utils-common），`clean compile` 仍 EXIT=0，启动侧由 logger 供类。
- **本仓 `mvn dependency:analyze` 不可用**（ASM 读不了 Java 25 产物，`Unsupported class file major version 69`，候选模块全部 EXIT=1），不得拿它当证据。判定「依赖是否真被用」走三层：① 源码 `import <真实包名>.`；② 源码里 `<真实包名>.` 字面量（反射 / `Class.forName` / SPI 索引 / 配置字符串）；③ `target\classes` 的 `.class` 与 `META-INF` 资源里搜 slash 形式前缀（`com/chua/x/`）。三层全 0 才可删，且必须配 `clean compile`。**包名必须查 jar 内真实前缀，不能按 artifactId 猜**（`utils-support-datasync-starter` 的真实包是 `com.chua.starter.datasync`，按 `com.chua.datasync` 扫只会得到假 0）；同理「jar 不在本模块 runtime classpath」也要先看是否已被等价 aggregate starter 替换（`spring-boot-starter-web` → `spring-boot-webmvc`）再判删除。脚本 `temp/slim-audit/{cp-check,audit3,audit3b,control}.ps1`，阳性对照（`control.ps1`）必跑，否则全 0 无法区分「确实没用」与「脚本没读到文件」。
- **`provided` 载体型依赖不能按「jar 自身包名」判未用（2026-11-30 定版，六仓 161 条核查，净删 6 条）**：`spring-support-swagger-starter` jar 内只有 21 个 `com.chua.*` 类，真正的注解 `io.swagger.v3.oas.annotations.*` 由它 `provided` 传递；按自身包名扫模块源码恒 0，删掉即编译失败。同类载体：`druid-spring-boot-4-starter`（类在 `druid`）、`spring-boot-starter-actuator`（`org.springframework.boot.actuate.*`）、`spring-boot-starter-webflux`（`WebClient`）、`spring-support-mybatis-starter`（`com.baomidou.*` / `org.apache.ibatis.*`）、`spring-boot-webmvc`（`org.springframework.web.servlet.*`）。判据 = **按它传递进来的 API 包**扫，而不是按 artifactId 自身的包。实测净删 6 条（tea / apm 的 datasource-starter / device+payment 的 `spring-webmvc` / device 零注解的 swagger / native-sysinformer-java8 的 lombok），6 模块 clean compile 全绿；`utils-support-multipart-starter` 的 `jakarta.servlet-api` 源码零 `jakarta.servlet` 字样仍不可删——`getItemIterator(ctx)` 的重载解析需要 `HttpServletRequest` 类文件，删后 javac 报「无法访问 HttpServletRequest」。报告 `D:\ch\验收报告\provided依赖零引用核查与精简.md`。
- **Spring 框架契约与 `slf4j-api` 除外**：`spring-beans` / `spring-context` / `spring-boot-autoconfigure` / `slf4j-api` 经父链获得（`slf4j-api` 全仓只由根 POM 管理，约 90 个 starter 零直声明；`spring-boot-autoconfigure` 仅约 10 个模块直声明），`dependency:analyze` 会把它们列进 `Used undeclared`，属既有口径，不新增直声明。父 POM `<dependencies>` 里的 `lombok`（provided）与 `jakarta.servlet-api`（provided）会出现在每个模块的 `Unused declared` 中，属继承项，不按零引用删。
- **删除依赖同步删除注释**：`<dependencies>` 内不得留下孤立说明，交付前 `ORPHAN=0`。
- **版本单源**：内部 starter 与 utils 制品都在根 POM `dependencyManagement` 托管，子模块不写 inline 版本；带 classifier 的制品同步托管 classifier。**三方制品同样单源**：`redisson` / `okhttp` 等第三方版本一律进根 POM 属性 + `dependencyManagement`，子模块只写 GAV。
- **web 容器只归宿主**：库模块需要 MVC 类型时用 `spring-boot-webmvc`（不带 Tomcat），`spring-boot-starter-web` 只允许出现在自带 `@SpringBootApplication` 的宿主；判据 `mvn dependency:tree -Dincludes=org.apache.tomcat.embed:tomcat-embed-core` 库模块为 0、宿主为 1。
  - Boot 4.1.2 实测陷阱：`spring-boot-starter-websocket` 会经 `spring-boot-starter-webmvc` → `spring-boot-starter-tomcat` → `tomcat-embed-core` 把容器带进库模块；只用 `spring-websocket`/`spring-messaging` API 的模块应改声明 **`spring-boot-websocket`**（只带 `spring-boot` + `spring-messaging` + `spring-websocket`，版本由 Boot BOM 管）。已按此整改 `server` / `cdp`，`utils-support-webrtc-starter` 因零引用直接删除该依赖。
  - 允许的契约例外：`collect` 的 `spring-boot-tomcat`（**provided**，`TomcatServletWebServerFactory`/`MimeMappings` 编译期契约）。common-ai 是业务库，不能再作为携带容器的宿主例外。`server`/`datapool` 已移除 AI 实现依赖：分别延迟消费 common 的 `ChatClientCatalog` / `TextChatService` Bean，不得恢复实现类名条件或让部署壳补 AI 依赖。
- **数据库驱动归部署壳**：`mysql-connector-j` 等驱动只在可部署壳以 `runtime` 声明，业务/公共模块用 `DataSource` 契约表达需求。
- **通用模块只依赖 common 的鉴权契约**：`@Permission`、`PermissionRules`、`AuthService`、`CurrentUser`、`TokenForIgnore` 归 `spring-support-common-starter`。只有直接使用 OAuth 客户端实现时才声明 `spring-support-oauth-starter`。
- **可选能力按真实边界拆分，不机械制造桥接 starter**（2026-12-01 覆盖旧「一律拆分」）：独立协议实现与后装能力仍可按需引入或经 OSGi 提供，不用 `optional` 掩盖冗余；用户明确合并的四个桥接能力属于各自核心，不得重新拆回。
  - `NewMailNotifier` 与 `SocketNewMailPublisher` 都归 common-account；宿主未开启 Socket 时，`ObjectProvider` 取不到会话模板即跳过，轮询与 SSE 仍保留。
  - 默认实现（如 `cluster.resolver=mysql`）必须在核心模块内；其余扩展按能力与部署边界判断，不保留失效的独立模块清单。

## 消息分发、通知与 Socket 边界（2026-12-01）

- **后端消息分发**使用 utils 的 `Dispatcher` / `DispatcherProvider`，由 `ServiceProvider` 选择实现；实际契约名是 `DispatcherProvider`，不是 `DispatchProvider`。Spring Bean 适配放对应中间件 starter：`redis-bean` 复用宿主 `RedisTemplate`（发布）与 `RedisMessageListenerContainer`（订阅，缺失时用宿主 `RedisConnectionFactory` 建托管容器），`event-bean` 复用 `ApplicationContext` 事件总线；不另建客户端，关闭分发器不能关闭宿主 Bean。线上格式固定 JSON，不依赖宿主模板的 valueSerializer。
- **消息通知业务**归 `spring-api-support-common-message-starter`：渠道、模板、站内消息与发送编排通过 `MessagePush` 等契约实现，不等同于底层分发总线。
- **前后端订阅发布**归 `spring-support-socket-starter`：会话、房间、事件与协议适配负责实时传输，不实现通知模板、通知台账或其它业务规则；通知业务可消费 Socket 契约推送，但两者不合并。

## 异步任务底座与 job 的边界（2026-12-10 定版）

- **asynctask 负责「一次任务怎么跑」，job 负责「何时跑、谁跑」**：核心在 `utils-support-datatask-parent/utils-support-asynctask-starter`（包 `com.chua.asynctask`，纯 Java + reactor + 虚拟线程），装配在 `spring-support-asynctask-starter`（`plugin.asynctask`）。状态机、取消、进度、超时、重播、冷却、任务链属 asynctask；cron/选主/SCHEDULER-EXECUTOR/misfire/告警/`sys_job` 台账属 job。
- **两条硬闸门**：asynctask 里出现 `@Job` / `CronTrigger` / `sys_job` / `Misfire` / `JobAlarm` → 违规；job 里出现自建执行池（`newVirtualThreadPerTaskExecutor`）或自己 `interrupt()` → 违规。改完 grep 必须为 0。
- **job 执行已收敛到 asynctask（2026-12-11）**：`plugin.job.executor-backend` 默认 `task`，旧的「本模块自持线程池直跑 handler」分支**已删除**（不装底座时任务直接失败并给出可读原因，不再静默回落）。`JobExecutor` 保留的线程池只承担「脱离 bus 回调线程」的异步边界，不再承载执行语义；`handler.init()` 由 `JobExecutor.lazyInit` 维护（底座不感知 `JobHandler` 生命周期）。
- **端到端回归 `temp/asynctask-job-e2e`（6/6）**：真实 Spring 上下文 + 真实 H2 三表 + 真实 `LeaderLoop` 扫描 → 派发 → 底座执行 → `sys_job_log` 落 SUCCESS，并验证手动触发与 `isManual()` 透传。**`cluster.resolver` 必须是 `in-memory`**：`mysql` 选主在单机/空集群表下拿不到 Leader，扫描循环不派发（这不是缺陷，多实例才需要 DB 选主）。
- **`legacy` 配置仍在但已无执行路径**：设了只打 WARN。真要回滚请回退 job 模块版本，不要指望配置开关——开关留着会让人误以为有两条路可走。
- **迁移回归过的两处（2026-12-11 实测，均已修）**：① **脚本（glue）任务**的处理器是运行时合成的、不在 `JobHandlerFactory` 里，`JobTaskAdapter` 若自己再按名查一次会统一报「处理器未注册」——执行入口必须接收**已解析的 handler**（`execute(handler, jobName, …)` 重载）；② 台账 `executeParam` 必须显式 `.param(executeParam)` 带进 `TaskSpec`，否则 `JobDispatchContext.param()` 恒为空（legacy 直跑时它从线程上下文取，迁移后走底座就断了）。
- **原始功能回归 `temp/asynctask-job-feature`（11/11）**：init 钩子、执行参数、超时、failRetry、重试回调、异常回调、告警、并发 SKIP、失败上抛、同 job 可重复触发、Glue 脚本。判定「迁移没丢能力」以它为准，不要只看端到端 6/6。
- **Glue 脚本在 JDK 25 下必须用 Groovy 5.x（已升级，2026-12-11）**：`utils-support-groovy-starter` 的 `groovy.version` 已从 `4.0.21` 升到 **`5.1.1`**——4.0.x 在 JDK 25 下编译脚本报 `Unsupported class file major version 69`，glue/脚本任务整体不可用。`spring-support-api-starter` 根 POM 的 `groovy.version` 也已从 `5.0.0` 对齐到 `5.1.1`。**但 Spring Boot 宿主的实际生效版本是 `5.0.8`**（`spring-boot-dependencies` BOM 管理，`mvn dependency:tree -Dverbose` 实测 `groovy:jar:5.0.8 - version managed from 5.1.1`；collect 等模块编译/运行都取 5.0.8）。**5.0.8 与 5.1.1 均为 5.x、JDK 25 均可用**：job 原始功能回归（`temp/asynctask-job-feature` 的 f11 glue）在两个版本下都 **11/11 通过**，lib 部署方式不再需要 OSGi 或手工换 jar。要强行单源到 5.1.1 必须在根 `dependencyManagement` 覆盖 Boot BOM，未做（会波及所有模块，需单独评估）。
- **OSGi 装 Groovy 实现 glue（2026-12-11，已打通 15/15）**：`utils-support-groovy-starter` 补 SPI 索引；自包含 bundle `dist/offline-packages/osgi/utils-support-groovy-starter-4.0.0.51-osgi.jar`（内嵌 `groovy-5.1.1`+`slf4j`，JDK 25 可用）。探针 `temp/groovy-osgi`：Felix 层 `GroovyOsgiProbe` **11/11**、Spring 层 `OsgiGlueProbe` **15/15**（osgi-starter 装配 → bundle 安装启动 → `BundleSpiAutoPublisher` 自动发布 → `ScriptFlow.resolve("groovy")` 命中 → 真实执行 glue 脚本）。
- **bundle MANIFEST 三条硬口径（实测）**：① `Import-Package` 只列**真正要宿主提供**的包（`com.chua.common.support.task.script` 等 4 个），**不要写 `*;resolution:=optional`**——它会把 `org.slf4j` 也标成外部导入，屏蔽 bundle 私有 `lib/` 里的同名类；② `!包名` 是 bnd 语法，**Felix 运行时不认**；③ 长 `Import-Package` 必须用 `java.util.jar.Manifest`/maven 写，手拼不折行会被截断（本轮「装上但类加载不到」的真因）。
- **Groovy 经线程上下文类加载器解析 slf4j**：bundle 私有 lib 里的 slf4j 不参与 TCCL，宿主 classpath 必须自带 slf4j（Spring Boot 宿主天然满足）。
- **打通前修掉的 5 处真缺陷（都是通用问题）**：① `BundleSpiAutoPublisher.readSpiIndex` 把整行 `别名=FQN` 当类名 → `Class.forName` 失败被 debug 静默吞（改为按 `=` 取右侧）；② `HostSpiRegistryBridge.registrationName` 用 `bundle符号名$类名` 作登记名 → 消费方按 `@Spi` 名取不到（改为 `@Spi` 名并对齐 `register` 的 `toUpperCase`）；③ 同上用 **bundle 侧 `Class`** 当登记键（OSGi 下与宿主同名接口是两个 Class 对象）→ 改为 `hostTypeOf()` 取宿主侧；④ `ServiceProvider.CACHE` 是 `ConcurrentReferenceHashMap`（SOFT）→ provider 被 GC 后重建空表、**运行期 register 静默丢失**（改强引用；`ServerFilterTest` 的 45→27、8→7 是既有红，回滚对照已验证与本次无关）；⑤ **真正的最后一环**：Spring 下 `ScriptProviderSpringRegistrar` 把 `ScriptProviders` 的发现器换成 `SpringScriptProviderResolver`，而它用 `SpringFactoriesLoader` **一次性快照且永不失效**、完全绕过 `ServiceProvider` → OSGi/运行期注册的引擎永远看不见。修复 = resolver 未命中时回退 `ServiceProvider.of(ScriptProvider.class).getExtension(...)`，`engines()` 合并两边（**消费方零改动**）。（2026-12-11 起 `ScriptProviders` / `ScriptProviderResolver` / `ScriptProviderSpringRegistrar` / `SpringScriptProviderResolver` 已全部删除，脚本引擎发现统一走 `ScriptFlow` + `ServiceProvider`。）
- **SPI「注册了取不到」的排查顺序（可复用）**：① 看 `getExtensions()` 有无名字——有=登记成功，问题在取实例；② 比对 `ServiceProvider.of(type)` 实例身份（同一实例才谈得上查不到）；③ 反射读 `definitionFinder.definitions`/`missCache` 排除缓存；④ 用 `getMethod("getServiceDefinition", String.class, Object[].class)` 调可变参数版；⑤ **最后查「有没有别处替换了解析器」**——本次就是卡在这条（`ScriptProviders.useResolver`，该类已于 2026-12-11 删除）。
- **`task` 后端下「跳过」不能记失败**：底座抛 `TaskRejectedException`（互斥/幂等/配额/队列满）时，`JobExecutor.invoke` 必须发 `JobLogEvent.skipped` 并跳过异常回调与告警，与 legacy 的 `concurrentPolicy=SKIP` 保持同一语义；否则上一次成功、下一次被跳过会把失败率打脏。
- **过滤器链的调用语义**：引擎必须调 `filter.doFilter(ctx, chain)`，由过滤器自己决定是否 `chain.doFilter`；只调 `before` 再递归会让**所有过滤器静默失效**（实测踩到，探针 p5 才暴露）。
- **进度帧不落库**：台账只存实例快照（`sys_async_task`），进度与日志在内存事件流里，重启后只能拿终态。
- **台账 DDL 用内联 `KEY`，不要写 `CREATE INDEX IF NOT EXISTS`**：后者在 MySQL 8 上不是通用语法（`common-service` 用过但未跨版本验证），内联 `KEY` 与 job 的 `V1.0__init_all_job.sql` 同口径；H2 MySQL 模式实测可执行（探针 `temp/asynctask-store-probe` 9/9）。
- **注解扫描与 `ObjectProvider<TaskHandler>` 会拿到同一批 Bean**：装配时必须按 **Bean 实例身份**去重（`IdentityHashMap`），否则每个处理器被注册两次、启动必失败（本轮真实上下文探针抓到的装配缺陷）。
- **`@AsyncTaskHandler` 的类必须实现 `TaskHandler`**：标注在不相关类型上直接启动失败，不做静默跳过。
- **脚本任务走公共 SPI，引擎名是大写**：`ScriptTaskHandler.engines()` 返回 `GROOVY`/`JAVA`/`PYTHON` 等（`ServiceProvider#getExtensions` 的约定），`resolve` 大小写不敏感；宿主要装引擎 starter 才有该引擎。**脚本正文不落台账**（只存 `script:groovy`），所以脚本任务不可重启恢复。
- **`delay`（相对）与 `at`（绝对时刻）互斥，调度统一走 `spec.waitMillis(now)`**：引擎只判 `spec.delay()!=null` 会让 `at` 静默失效（任务立即执行）——`at` 由另一会话加入时必须同轮接通调度与 `build()` 传参，否则是「字段存在但行为缺失」。
- **SSE 续传的窗口是环形的**：每任务只保留最近 200 帧，`eventsSince` 超出窗口只补保留段；断线超过窗口的任务别指望全量补帧，用快照 + 新帧即可。
- **「装配 + 台账 + 重启恢复」是独立一条链路**：`temp/asynctask-persist-probe`（8/8）用真实 Spring 上下文 + 真实 H2 + 模块真实 DDL 验证——提交落库、伪造遗留 `RUNNING`/`QUEUED`、二次启动收口为 `FAILED("节点重启…")` 且 `QUEUED` 被重投执行。**探针里 `@Bean DataSource` 不能与静态工厂同名**（`dataSource()` 递归自己 → `StackOverflowError`，本轮实际踩到）。
- **三层闸门的语义别混**：`exclusiveKey` 只挡「运行中」（排队可同时存在）；`idempotencyKey` 跨「排队+冷却+运行」且完成即放行；`handlerConcurrency` 按处理器名计数。三者任一冲突都按 `onConflict` 走 SKIP/REJECT，SKIP 记 `SKIPPED` 不计入失败率。

## 任务分发并入 asynctask（2026-12-11 用户定版）

- **归属与坐标**：`spring-support-taskdistribution-starter` 已并入 `spring-support-asynctask-starter`，父 POM 不再登记旧坐标、本地仓旧 jar 已删除。Java 包名 `com.chua.starter.taskdistribution.support.*`、配置前缀 `plugin.taskdistribution`、端点 `/v2/taskdistribution/**` 与表 `sys_task_store` 全部保持不变；DDL 并入 asynctask 的 `V1.0__init_all_asynctask.sql`（旧文件已删，`CREATE TABLE IF NOT EXISTS` 幂等，存量库因文件名变更会重跑）。
- **`dispatch` 任务类型**：utils asynctask 新增 `com.chua.asynctask.dispatch`（纯 Java）——`TaskDispatchRequest` / `TaskDispatchResult` / `TaskDispatchClient` / `LocalTaskDispatchClient` / `HttpTaskDispatchClient` / `RoutingTaskDispatchClient` / `TaskExecutorDispatcherListener` / `DispatchTaskHandler`。`DispatchTaskHandler` 名为 `dispatch`，参数是请求 JSON；Spring 装配时作为 `TaskHandler` Bean 自动注册（`plugin.taskdistribution.enabled=false` 时不注册）。
- **执行器桥不可省**：`DispatcherProvider` 必须挂 `TaskExecutorDispatcherListener`，否则 `receive(task)` 只出队不执行、任务永远停在 PENDING（旧模块就缺这条接线，本次已补）。缺 `TaskExecutor` 时任务立即失败并回传「未找到任务执行器」。
- **派发语义（重要）**：`remote=false`（默认）且没有 `targetNodeId`/`tags` 时**只走本机**；只有显式目标、标签或 `remote=true` 才按 `NodeTable` 策略选远端。远端不可用**不静默回落本机**，直接失败并给出可读原因。工作端节点除 `plugin.taskdistribution.nodes[]` 静态登记外，scatter 可用时自动同步（见下条），静态节点另有 20s 保活重登记（NodeTable 心跳超时 60s）。
- **scatter 集成（2026-12-12）**：`ScatterNodeSynchronizer` 从 `Scatter` 成员表同步 `protocol=http` 的业务端点进 `NodeTable`（`serverId` 即 `targetNodeId`，端口是 `server.port`），跳过本机 `nodeId:http` 与 tcp/udp 组网条目，下线自动摘除；默认 5s 刷新。**不依赖 `spring-support-scatter-starter` 编译期**，只注入 utils 的 `Scatter` 契约（宿主装了 scatter 才生效，未装退化为静态 `nodes[]`）。架构图与配置见 `spring-support-asynctask-starter/docs/taskdistribution-architecture.md`。**job 的 `dispatchMode=LOCAL/REMOTE` 是既有执行器命令通道，不与任务级派发合并**（避免两份远程派发实现）。
- **任务派发页已挂载（2026-12-12）**：monitor 前端新增 `@pages/task` 依赖、vite alias、tsconfig paths，`src/router/index.ts` 展开 `taskRoutes`（`/task` 分组 → `/task/dispatch`）。8848 真实浏览器冒烟：登录 → `#/task/dispatch`，页面/标题/菜单均可见，`GET /v2/taskdistribution/task/list|node/list` 真实发出（8082 旧包时 404，部署新 jar 后即通）。
- **远端提交端点**：`POST /v2/taskdistribution/task/submit`，body 为派发请求 JSON。配置 `plugin.taskdistribution.token` 后必须带 `X-Task-Token`；未配置令牌时只接受本机回环地址（避免无鉴权的任务执行入口暴露到网络）。该端点不加 `@Permission`（机器调用没有 OAuth 用户），只靠令牌/回环闸门。
- **线程副作用**：合并后只要宿主引入 asynctask-starter 且未关闭 `plugin.taskdistribution.enabled`，就会多出派发消费线程、TaskManager 超时线程与 NodeTable 心跳线程（各 1 条，懒执行队列）；不需要任务分发的宿主显式 `plugin.taskdistribution.enabled=false`。
- **部署口径**：lib 里必须删除旧 `spring-support-taskdistribution-starter-*.jar`（同名自动配置类会导致重复 Bean / 类冲突）；`spring-support-asynctask-starter` 与 `utils-support-asynctask-starter` 必须同批更新（新 `dispatch` 类在 utils 侧，Spring 侧只做装配）。
- **验收**：`temp/asynctask-context-probe/TaskDistributionContextProbe` **12/12**（真 Spring 上下文：控制器/处理器/本机客户端装配、`dispatch` 任务真实执行、缺执行器失败语义、提交端点回环放行/非回环拒绝）；`temp/asynctask-dispatch-probe/HttpDispatchProbe` **7/7**（真 JDK HttpServer：令牌头、请求体、状态轮询、无节点拒绝、路由远端/本机）；`temp/asynctask-dispatch-probe/ScatterSyncProbe` **7/7**（真实 `DefaultScatterServiceDiscovery`：只同步 http 业务条目、跳过本机/组网条目、下线摘除）。回归：`ContextProbe` 8/8。

## OpenTelemetry 装配与日志链路（2026-12-11 定版）

- **Spring 绑定只在 parent 层**：链路装配由两个 logger 专属模块承担，APM 不再参与追踪——`spring-support-logger-opentelemetry-starter` 提供 `plugin.logger.opentelemetry.*` 配置、`OpenTelemetryClient` Bean、进程级登记与 HTTP 请求级 Span 过滤器；`spring-support-logger-skywalking-starter` 提供 `plugin.logger.skywalking.*`（url/username/password/timeout）写入进程级 `SkywalkingSettings`。两者都不实现 `ApmProvider`（`spring-support-apm-opentelemetry-starter` / `spring-support-apm-skywalking-starter` 已删除）。utils 的 `utils-support-opentelemetry-starter` / `utils-support-skywalking-starter` 是纯 Java，**不得**再加 `@ConfigurationProperties`/`@AutoConfiguration`（`规则.md` §8.1）。本仓根 POM 已把 `opentelemetry-api/sdk` 固定 1.66、`sdk-trace` 固定 1.68，否则 Spring Boot BOM 会把 sdk 拉回 1.62 导致离线仓解析失败。
- **logger 与 APM 的链路靠 SPI，不靠依赖**：`spring-support-logger-starter` 的 `TraceContexts` 按名读取 `com.chua.common.support.trace.TraceContextProvider`（`skywalking` / `opentelemetry`），把标识写入 MDC；`LoggerEvent` 新增 `otelTraceId`/`otelSpanId`，`MemoryLoggerEventStore`（内存与 KV 共用）优先按 `otelTraceId` 聚合、`traceProvider` 标明来源，`query(traceId)` 两个标识任一命中即可。`/v2/logger/trace/spans` 早已按 provider 名查引擎，装本模块后 `provider=opentelemetry` 直接可用。**前提是业务线程里 Span 处于 `makeCurrent()` 状态**，否则日志没有链路可关联。日志测试 `LoggerTraceAggregationTest`（3/3）在 `spring-support-logger-starter`。
- **194 部署 logger-OTel 的最小 jar 集与一个已踩的坑（2026-12-11 实证）**：除两个桥接模块 + `utils-support-opentelemetry-starter` + OTel SDK（api/sdk 1.66、context/common/sdk-common/sdk-trace/sdk-metrics/sdk-logs 1.68）外，**必须补 `utils-support-runtime-protocol-4.0.0.51.jar` 与 `opentelemetry-sdk-testing`**——`OpenTelemetryClient` 的方法签名引用了 `com.chua.runtime.protocol.{Trace,Span}`，Spring 的 `InitDestroyAnnotationBeanPostProcessor` 会反射 `getDeclaredMethods`，缺类直接 `NoClassDefFoundError` 让容器起不来；默认内存导出器还要 `InMemorySpanExporter`（sdk-testing）。另外 194 lib 里已存在 `opentelemetry-api/common/context 1.62`，与新版同 artifact 并存时按文件名字典序 1.62 会胜出，**必须先把 1.62 改名停用**。部署务必避开其它会话的维护窗口（当时 8082 被另一会话停机维护，我们插进去导致约 20 分钟不可用）。**同一实现类被多个 SPI 索引资源登记会让 `/trace/spans` 误报「名称不唯一」**：`LoggerSpanController.engines()` 已改为按「名称 + 实现类」去重（同类重复不算歧义，只有同名异类才拒绝）。**`/v2/logger/events` 的时间过滤会“查不到最近事件”**：`KvLoggerEventStore.query` 从最旧键**升序**扫描，带 `start/end` 时要从头扫到窗口，扫描预算耗尽就返回空——看起来像「日志停了」，其实数据在 `sys_support_kv` 的 `logger:<app>:<D16 时间戳>:<seq>` 里；近期查询要么带 `cursor=logger:<app>:<now-Δ 的 D16>` 从尾部起扫，要么直接用 `/traces`（降序）。键里时间戳就是 `D16`（含前导零），多补 `000` 会落回最旧。
- **logger 采集停摆根因与排查口径（2026-12-12 实证并修复）**：`TcpSyncServer.ClientConnection` 的 `readBuffer` 固定 32KB，`appendBuffer` 满后静默丢弃尾部字节；日志批处理单行 JSON 帧常超 32KB，大帧永不完整、且其后所有帧与残缺行粘连整体丢失（本地回环探针复现：小帧 5/5、大帧 0/3、突发 0/100；修复后 108/108）。修复在 utils 层 `TcpSyncServer`：读缓冲按需扩容至 `MAX_LINE_BYTES=8MiB`，超限行进入丢弃态直到行尾并限频 WARN，连接继续服务后续帧（部署到 194 采用单类热补 `TcpSyncServer.class`/`TcpSyncServer$ClientConnection.class`，未整包替换 common jar——整包会带入他会话在途改动）。可观测性已补齐：客户端 `send` 失败、队列满丢弃、服务端解析/入库失败均限频 WARN，批处理与接收端有 60 秒计数输出（`[logger] 批量发送计数` / `[logger] 接收端计数`）；`jcmd GC.class_histogram` 可逐个确认 appender/collector/batcher/transport/store 各 1 个。线上验证（194:8082）：DB 最大键持续前进、日志带 `otelTraceId/otelSpanId`、`trace/spans?provider=opentelemetry&traceId=<id>` 命中同一 Span（endpoint 如 `POST /ms/datasource/48/top`）。注意 KV 的 `query` 按 traceId 时从最旧键升序扫描，近期事件需带 `cursor=logger:<app>:<D16 时间戳>` 跳尾（如 `traceId` + `cursor`），否则扫描预算耗尽返回空——与大帧丢弃是两个独立现象。

## 交付闸门

`grep` 跨模块持久层引用 = 0；无反向依赖、无重复实现；`mvn -o -q compile -DskipTests` EXIT=0；编码 `BOM=0 / U+FFFD=0`。任一项不满足不得声称完成。

## SPI 扩展注册（易踩坑）

新增 `@Spi` 扩展实现（如 `GlobalSettingProvider`）且未标 `@AutoSpi` 时，必须手工在 `src/main/resources/META-INF/extensions/<SPI 接口全限定名>` 追加实现类全限定名。该文件是 git 跟踪的源码资源，编译期不会为纯 `@Spi` 类自动生成索引；漏加则编译绿但启动时静默不注册（如设置分组永不初始化）。

**`LockProvider` 索引必须齐（2026-12-16）**：utils 登记 `object/filesystem/semaphore/circular`（类上 `@Spi` 名分别是 `object`、`filesystem`、`semaphore`、`circular`）；`spring-support-redis-starter` 登记 `redis=com.chua.starter.redis.support.lock.RedisLockProvider`。**索引缺一条 = `lock("<名>")` 静默回落 `ObjectLockProvider`（单 JVM 锁），分布式幂等直接失效**；`LockFlow` 为此新增 `strict(true)`（缺实现即抛错，列出已注册名），幂等路径默认走严格模式。**redis 锁的 SPI 条件是「容器里真有 RedissonClient」**：`LockTemplateConfiguration` 在有该 Bean 时 `RedisLockProvider.bind(client)`，否则不绑定；SPI 实例拿不到 Spring 上下文，只能靠这个静态入口表达条件，`available()=false` 时取用方必须显式报错而不是降级。

索引口径（2026-11-26 全仓对账实证，704 个索引 / 1548 条实现行）：

- **索引文件名必须等于接口当前的 FQN**。接口随包结构迁移改了包名而索引留在旧文件名时，整份索引静默失效（`CustomServiceResolver` 按 `<接口 FQN>` 找文件，键不存在就连加载都不会发生）；同名旧键文件应改名而不是另存新文件。
- 索引行支持 `别名=FQN` 与裸 FQN；**SPI 名称会被规范化成大写**（`file_viewer` → `FILE_VIEWER`），探针按小写判存在会假红。
- 加载只做 `Class.forName` + `isAssignableFrom`，**不要求 `@Spi` 注解**；行内类名写错（类已改名）时该行被静默跳过，表现为「索引在、实现不在」。
- 实现类落在**接口包及其子包**下时可被 `SamePackageServiceResolver` 扫到，索引非必需；只有跨包实现才必须登记（datapool 的 nginx 实现属前者，框架侧不需要 nginx 索引）。
- 定期对账脚本 `temp/namespace-audit/index-audit.js`：判据 = 索引键接口存在 + 每行实现类存在，输出 `MOVED/MISSING` 计数。

可达性对账口径（2026-11-26 二轮，`temp/namespace-audit/spi-reachability-audit.js`）：

- 判「可达」必须同时认四条发现路径：**索引登记**、**同包扫描**（`SamePackageServiceResolver`，只扫接口包及其子包，跨包实现扫不到）、**Spring 托管**（`@Service`/`@Component` + 注入取用，不走 `ServiceProvider`）、`@AutoSpi` + 注解处理器生成（仅 utils 侧有处理器）。只按索引判会把同包/Spring 托管实现误判成缺失。
- 判「真隐患」要再加一条：**仓内存在 `ServiceProvider.of(<接口>.class)` 之类的真实消费点**。没有消费点的实现漏登记不产生行为差异（服务器实现类多由工厂按名/同包扫描创建），登记留档即可，不要为凑零而批量补索引。
- 同一接口的多个实现分散在多个模块时，索引文件放在**实现所在模块**即可——`CustomServiceResolver` 用 `classLoader.getResources()` 遍历，多 jar 同名索引会合并；不必集中到接口所在模块。
- 审计脚本自身两类假象要排除：嵌套实现/接口的键名是 `Outer$Inner`（按 `Outer.java` 定位会误报不存在），以及 `@SpiIgnore` 标记的类是有意不登记。

split-package 扫描口径（2026-11-26 修正，旧结论作废）：

- **模块粒度 = `src` 之前的完整相对路径**（`utils/utils-support-core-parent/utils-support-network-starter`），**不能取上层目录**。取父目录会把同一 parent 下的兄弟模块并成一个「模块」，兄弟模块之间的同包跨模块被误判为「同包同模块」，扫描结果假绿。
- 按错误粒度曾得出「SPLIT=0」；按正确粒度实测曾暴露 **4 处**，**2026-11-26 已全部整改归零**（复跑 `SPLIT_SCAN javaFiles=10340 packages=2272 SPLIT=0`）：
  - `com.chua.common.support.network.tcp`：`VertxTcpClient` → `com.chua.vertx.support.client`（接口 `TcpClient` 仍留 common）。
  - `com.chua.datalake.support.engine`：`HttpDatalakeQueryEngine` → `com.chua.datalake.support.query`（sink 侧 `DefaultPipelineEngine` 仍留原包）。
  - `com.chua.ffmpeg.support.processor`：`JavaCVFFmpegProcessor` → `com.chua.ffmpeg.support.processor.javacv`（它只 `implements FFmpegProcessor`，不继承 `AbstractFFmpegProcessor`）。
  - `com.chua.starter.service.configuration`：`ServiceConfiguration`、`CommonServiceSchemaInitializer` → `com.chua.starter.service`（configuration-starter 的 6 类不动，`SysSettingEnvironmentPostProcessor` 还登记在 `spring.factories`）。
- 迁移记录与运行时证据见 `D:\ch\验收报告\包结构残留寄宿迁移评估.md`、`D:\ch\验收报告\包结构整改.md`；扫描脚本 `temp/namespace-audit/split-module-level.js`。
- `@ComponentScan("...")`、`scanBasePackages = {"..."}`、`AutoConfiguration.imports` 里的包名/FQN 都是**字符串**，改包名时编译不报错，迁包必须逐条 grep 这些字面量。

按名取用与字符串 FQN 对账口径（2026-11-26 三轮，`temp/namespace-audit/spi-name-lookup-audit.js`、`fqn-string-audit.js`）：

- **`getExtension("名字")` 未命中不抛异常**，`DefaultServiceProvider` 静默回落 `getDefaultImpl()`（多数接口无默认实现 → `null`），所以「编译绿 + 无报错」证明不了按名可达。判据：实现 FQN 必须出现在该接口索引文件里，或同包扫描范围内，或调用方先走 Spring `getBeansOfType`；**不要按索引行文本反推运行期名字**（无别名时名字来自实现类 `@Spi`/`@Extension`/`@Component`）。
- 空名字 `getExtension("")` 走 `singleDefinition()` / `getDefaultImpl()`，属默认解析，别当按名缺陷统计。
- 字符串 FQN（`Class.forName`、`ServiceProvider.of(String)`、`SettingDefinition` 默认值、`spring.factories`、`*.imports`）在改包名时全部失联且编译无感。**`plugin.api.spi.mapping.<别名>` 的值必须是 SPI 接口 FQN（不是实现类）**——它被 `SpiOptionController` / `OptionalProvider` 直接交给 `ServiceProvider.of(String)`，写成不存在或旧包名的类时 `options()` 静默返回空列表，前端表现为 SPI 选项下拉为空。
- 审计出的 `Class.forName` 悬空项要先分层：`ClassUtils.isPresent` / `ReflectUtils.forName` + null 兜底的是**可选依赖钩子**（缺类即不注册，属设计），`instantiate` 后回落内存/文件实现的是**死兜底**，只有被当作真实类型直接使用、且无兜底路径的才是缺陷。

配置资源 FQN 对账口径（2026-11-27 四轮，`temp/namespace-audit/fqn-string-audit.js` + `exclude-probe.js`）：

- **`spring.autoconfigure.exclude` 写旧包名不会报错**：Spring Boot 的 `AutoConfigurationImportSelector#checkExcludedClasses` 先用 `ClassUtils.isPresent` 过滤，类不存在即静默丢弃——排除意图整体失效（实例：oauth 宿主 5 条 exclude 全是旧包名，AI 的 core/protocol/cache 自动配置一直在装配）。
- 反向更危险：**类存在但没登记进 `AutoConfiguration.imports`** 时写进 exclude，启动直接抛 `IllegalStateException: ... could not be excluded because they are not auto-configuration classes`。所以「把旧包名照字面改成新包名」可能把静默失效变成启动失败——先确认该类是否在 imports 里；被 `@ComponentScan` 扫到的 `@AutoConfiguration`（如 ai 的 `RagAutoConfiguration`、`AiCacheKeyGeneratorAliasConfiguration`）无法用 exclude 排除，也不需要排除。
- `META-INF/native-image/**` 的 `reflect-config.json` / `proxy-config.json` 同样是 FQN 字符串：只影响 native 构建（JVM 运行不读该文件），迁包后条目静默不命中、类被删除后成为过期条目；判定要求「简单名在某模块源码里有定义」，改包名前先 grep 类定义，别按相似度猜。

注解字符串与 imports 文件名对账口径（2026-11-27 五轮，`temp/namespace-audit/annotation-string-audit.js` + `autoconfig-imports-audit.js`）：

- 注解里的包名/类名（`@ComponentScan`、`@SpringBootApplication(scanBasePackages=...)`、`@MapperScan`、`@ConditionalOnClass(name=...)`、`@ImportResource`、AOP 切点里的类型）全是**字符串**，迁包/删模块时编译不报错。包不存在时组件扫描与 MyBatis mapper 扫描都是 **0 候选 + 只打 debug 日志**，能力整体消失而无告警；`@ConditionalOnClass(name="<包名>")` 写包名更是必失败（`ClassUtils.isPresent` 只认类）。
- **`META-INF/spring/*.imports` 的文件名本身也是易失字符串**：Boot 4.2 `ImportCandidates.LOCATION = "META-INF/spring/%s.imports"`、`AutoConfigurationImportSelector#getCandidateConfigurations` 用 `autoConfigurationAnnotation`（默认 `AutoConfiguration.class`）调用它 → 写成 `org.springframework.boot.autoconfigure.EnableAutoConfiguration.imports` **整份文件无人读取**，模块自动配置从未装载（实例：api 仓 achievement / signin 两模块，自 2026-11 建模块起就是坏的）。文件内容必须是**每行一个类 FQN**（`#` 可注释），写成 `spring.factories` 的 `Key=\` 续行格式时被读取方当成类名 → 只改文件名不改内容是「静默失效 → 启动失败」。
- **模块自足**：`@ComponentScan(本模块包)` + `@MapperScan(本模块 mapper 包)` 应写在本模块的自动配置类里（`SystemAutoConfiguration` / `SsoAutoConfiguration` / `ServiceConfiguration` 口径），不要让宿主补扫描包——宿主既不该知道模块内部包名，少写一处就等于整块能力消失。同一配置类既被 imports 登记又被 `@ComponentScan` 扫到时，Spring 会按类合并 `ConfigurationClass`，`@Bean` 不会重复注册（`SystemAutoConfiguration` 长期如此运行）。
- 审计脚本必须**先剥注释再匹配注解**：注释里出现 `@ConditionalOnClass` 会让后续括号匹配错位，实测产生 4 条 `CLS_MISSING` 假阳性（真值 0）。

## Javadoc 注释三坑（2026-11-25 实证）

- 注释体内**禁止出现字面 `*/`**（如 cron 表达式 `*/30` 会提前截断注释导致编译失败），须写成 HTML 实体 `*&#47;30`。
- 但 `{@code}` / `{@literal}` 体内**不解析 HTML 实体**（JDK 25 javadoc 实测原样输出 `&#47;`），实体方案只对普通 HTML 上下文（`<code>`、纯 `<pre>`）有效；含实体或裸 `<=` 的示例块应脱壳为普通 `<pre>`，并把 `<=` 转义为 `&lt;=`。
- 严格 javadoc 检查（-Xdoclint）跑整模块时：`-J-*` 启动器参数**不能进 @argfile**（放命令行）；@argfile 里超长单行 `-classpath`（约 59K / 数百 jar）会被 javadoc **静默丢弃**——全部第三方 import 报「程序包不存在」、100 错误上限中断，doclint 没跑到语法检查，结论是假阴性。可靠做法 = pathing jar（MANIFEST `Class-Path` 列全部 jar，`-classpath` 只放该 jar 一个短路径；样例 `temp/doc-verify/build-pathing.ps1`）。

## 行为探针验证套路与坑（2026-11-25 二阶段实证）

对 starter 文档做行为断言验证（真实 Spring 上下文，禁 mock）时的定版做法与坑：

- **Spring 7.0.10 已移除 `DefaultListableBeanFactory#setLazyInit`**：探针要全 Bean 懒加载时，用 `addBeanFactoryPostProcessor` 遍历全部 BeanDefinition 置 lazy（CCPP 之后、实例化之前执行，语义等价、版本无关）；样例 `temp/doc-verify/p0/src/docverify/p0/R.java` 的 `R.lazy(ctx)`。
- **pathing jar 的 manifest `Class-Path` 运行时 JVM 不解析**（javac 才解析；目录条目缺尾斜杠疑为主因）——javac 编译探针可用 pathing jar，`java` 运行时必须改用 **@argfile 直读 `target/cp.txt`**（`mvn -o dependency:build-classpath` 生成，反斜杠转正斜杠），顺带规避 32K 命令行限制。
- **@argfile classpath 必须把工作区相关模块 `target/classes` 前插**：maven 仓里的同 groupId 旧 jar 可能缺本会话新增的类（实例：common-starter 旧 jar 缺 `CollectAiInvoker`，导致 AiConfiguration 解析即失败）。
- **宽扫描配置类在普通 `AnnotationConfigApplicationContext` 下 refresh 必失败**：组件扫描面会拖入依赖 Web 作用域的宿主 Bean（如 `sysLoggerPointcutAdvisor` 注入 `HttpServletRequest`），BPP 注册阶段必炸。但**条件评估与 BeanDefinition 注册发生在更早的配置类解析阶段**——验证 `@ConditionalOn*` 装配语义时，catch refresh 失败后继续用 `ctx.getBeanFactory().containsBeanDefinition(...)` / `getBeanNamesForType(...)` 做定义级断言，结论依然有效；中断原因记 INFO 即可。
- **D3 类冲突验证**：消费方 `@Bean` 方法必须以冲突类型作**方法参数**（`@Bean Consumer c(AlipayClient client)`）由容器按类型解析，不能 `new Consumer(null)`；这样 `getBean(Consumer.class)` 才会真实抛 `NoUniqueBeanDefinitionException`。
- **DefaultAlipayClient 构造期校验密钥格式**：哑字符串触发「创建支付宝客户端失败」。探针现场 `KeyPairGenerator` 生成 RSA 密钥对（PKCS8/X.509 Base64）填 `private-key`/`alipay-public-key`——这是合法生成的测试密钥，不是 mock。
- **真实产品缺陷（待修复）**：`AliyunAlipayProperties.keepAliveDuration` 默认 300000ms，超出支付宝 SDK `AbstractAlipayClient.setKeepAliveDuration` 的 60s 上限（`AlipayApiException: 连接超时时间不能超过60s`）——`plugin.aliyun.alipay.enabled=true` 且不显式调低该值时 `alipayClient` Bean 必然创建失败。修法：默认值 ≤60000 或 factory 内钳制。
- PS 5.1 驱动探针：`Start-Process` 后 `$proc.ExitCode` 常为空（只判 EXITED/TIMEOUT）；`*>`/`2>&1` 重定向 native 进程输出写成 UTF-16LE（读日志先验 BOM，或用 `-RedirectStandardOutput` 参数）；javac 编译探针必须带依赖 classpath（`classes;<模块>.jar`）。
- **scatter 探针与鉴权注入口径（2026-11-30 实证）**：`ScatterBuilder` 没有 fluent `authToken(...)`；控制面 HMAC 鉴权要 `new ScatterSetting()` 设 `setAuthToken` 后 `new TcpScatterBuilder(setting)` / `new UdpScatterBuilder(setting)` 注入（jar 已含字段与构造器，无需改 utils）。双节点真实探针若注册的业务端点端口未监听，心跳会按 `fail-remove-count` 把 http 条目剔除——探针把 `heartbeatInterval` 调到 60000 再断言。转发故障转移用真实 JDK `HttpServer`（存活端口）+ 死端口组合验证（`ScatterForwardEngine` 已与 Servlet 解耦），熔断用 `ScatterPeerBreaker` 状态机直测，不 mock。
- **scatter 可靠性探针发现并修复的四处真实缺陷（2026-12-01）**：① `healthCheck` 曾按发现轮周期执行、`heartbeatIntervalMillis` 仅当开关（配 60s 仍每轮探活、业务条目被快速误剔）——改为按心跳周期时间门控；② `RouteModeDiscovery` 无视 `autoDiscovery=false` 仍扫本机 254 地址，首轮长时间阻塞导致发现轮停摆（rounds 恒 1、心跳不跑）——已加关闭守卫；③ `mergeRemote` 一律用本节点 path 合并远端条目，PUSH 会把不同 service-path 的条目塞进本组——已加 path 守卫；④ 对端公告的旧副本会覆盖本节点自署业务条目的权重（本地更新被打回）——已拒收 self / `nodeId:` 前缀 / `owner-node-id` 匹配的远端副本，starter 注册与改权重同写 `owner-node-id`。探针口径：JDK `HttpServer` 默认单线程执行器，并发测试必须 `setExecutor(pool)`；engine 超时在忙机给 ≥6s；非守护线程池会让探针 JVM 不退出，结尾必须 `System.exit`。
- **scatter starter 配置口径（2026-12-01 用户定版）**：前缀是 **`plugin.scatter`**（与其它 starter 的 `plugin.*` 一致，`ScatterProperties.PREFIX` 单源，旧 `scatter.*` 不再读取；管理面为 `plugin.scatter.management.*`）；**缺省开启**（`@ConditionalOnProperty(..., matchIfMissing = true)`，显式 `false` 才零装配）；**组网端口缺省 = `server.port + 12345`**（`Project.applicationPort` 优先，推导越界 >65535 才回退空闲端口并告警）。含义：宿主只引依赖不写任何配置即组网，同业务端口的多实例端口天然一致；业务端口不同的实例必须显式统一 `plugin.scatter.port`。默认开启后引入本 starter 的宿主（api/monitor/system 等）会监听该组网端口并做子网 gossip 扫描，不需要的宿主显式 `plugin.scatter.enabled=false`。
- **scatter 热路径性能定版（2026-12-01，200 成员基准）**：① 服务表读路径改为**按路径不可变快照 + 全局版本校验**（读零分配）：`getServiceAll` 27.2→0.45µs；`getService` weight 41.6→3.7µs、random 36.1→0.19µs、round 32.9→0.14µs。② LB 选择零分配：Weight 去掉每选 `double[]` 分配（真实权重 200 节点：~2.5→0.49µs；CAS 总量缓存 + 衰减阈值归一化，分布 200/200、最大占比 0.5%，不再塌缩到首节点），Random 去掉每次 `Collections.shuffle`（3.8→0.03µs）。③ gossip：announce 按服务版本缓存 JSON 字节（39KB 表：1.1ms→0.1µs），REQ 响应载荷同口径按 path+版本缓存（多 peer 同轮只序列化一次），`mergeRemote` 改批量索引合并并对「仅权重变化」原地 `setWeight`（稳态重复公告不复制整表；200 远端稳态 6.26ms→0.15ms，约 30×），REQ 直接传已编码载荷。④ 心跳只探 tcp/udp 控制面条目（http 业务条目用帧探活必失败会误剔；剔除控制面条目时同步清扫 `nodeId:xxx` 业务条目），探活改 4 线程并行。⑤ getService 在版本未变且查询条件一致时直接复用最近 LB，跳过快照查找与 cacheKey 拼接。⑥ 三轮回：自重权重波动 <1% 跳过 updateService、条目无实质变化不失效快照；转发 `retries=0` 返回 `List.of(selected)`、`Request/Response` 记录去掉重复防御拷贝；本机 echo 交替 A/B（热态）engine p50 406µs vs 裸 HttpClient 269µs（约 1.5×，增量来自请求快照/响应头物化/指标），20×100 并发 4.6k rps。**注意**：快照以全局 `serviceVersion` 失效——任何直接写 `localCache` 的子类必须在写后 `incrementServiceVersion()`（Redis/PeerMesh/Registry 系列已满足）；weight 策略仍是 O(n)/次（权重按选择衰减，无法稳定前缀和），大表热路径推荐 round/random。

- **本地仓上游制品陈旧会伪装成编译错误（2026-11-27 实证）**：`mvn -pl <模块>` 不带 `-am` 时上游依赖取 `D:\maven-repo` 里的 jar；该 jar 比上游源码旧，下游就报「找不到符号」——实例：`eduai` 报 `PaperAiService.QuestionDraft`（嵌套类）/ `generateQuestionDrafts(...)` / `MarkingOutcome.isUnavailable()` 缺失，真因是 `spring-support-ai-starter` 制品停在 11-21，而这三个符号是之后才入源码的。判定：① 报错符号所在文件 `git status` 干净且在 HEAD；② 比对制品 mtime 与上游提交时间；③ 用类字节核对符号（嵌套类条目名是 `PaperAiService$QuestionDraft.class`；`isUnavailable` 由 `@lombok.Data` 生成，在 `PaperAiService$MarkingOutcome.class` 里，主类里搜不到）。修法：先 `mvn -o install -DskipTests -pl <上游模块>` 再装下游；**不要改下游源码去迁就旧 jar**。

## 数据同步（datasync）业务归属

- 同步任务（`ms_sync_task` / `ms_sync_task_run_log`）、`SyncTaskController`/`SyncTaskService`、`support/datasync` 引擎（源读取、字段映射、Sink）全部属于 `spring-support-datapool-starter`；monitor 只依赖它并做宿主装配，不得在自己模块内实现同步业务。CSV 直灌（`JdbcCsvLoader` 五方言实现 + `JdbcCsvSpooler` 分段器）属通用能力，归 utils-support-datasource-starter，datapool 只消费并联编排全量「文件导入」通道。
- 端点路径沿用前端契约 `/ms/monitor/datasync`、`/ms/monitor/bulkimport`（`BulkImportController` 类级 `/ms/monitor`），迁移模块不改 URL。
- CSV 直灌与全量「文件导入」通道：SPI `JdbcCsvLoader`（mysql/mariadb/postgresql/h2/duckdb，本模块只经 `JdbcCsvLoaders.find(url)` 消费）、分段器 `JdbcCsvSpooler` 均在 utils 层 `com.chua.datasource.support.csv`；datapool 侧 `MonitorCsvSpoolSyncSink` 只做编排（每段立即导入、失败留段、OVERWRITE 先 `truncate()`）。开关只存 `ms_sync_task_targets` JSON，不加库列。迁包时索引文件名与行内实现 FQN 必须同改，否则整份索引静默失效。
- **数据变化步骤必须进同步日志（2026-12-11 定版）**：`MonitorJdbcSyncSink`（OVERWRITE 清空、逐批提交）与 `CdcRowApplier`（逐条增删、批量提交、跳过删除）通过构造器 `Consumer<String>` 把「目标表 + 操作 + 行数/主键」写进 `SyncTaskRunLogBuffer`，没有日志出口（引擎调度 / 探针）时传 null 保持静默。逐批最多逐条记 200 批、CDC 逐条最多 200 个变更，超出只记合计，避免把单次 500 行日志预算耗尽后连收尾汇总一起被截断。`extractReadWrite` 同时认「写 N 行」与「写入 N 行」（逐批行「写入第 N 批」不匹配），CDC 汇总的写入数因此能在同步日志列表里显示；累计仍取最后一次命中。

## CDC 能力探测（2026-12-07 定版）

- **同步模式目前三种**：`FULL` 全量、`INCREMENTAL` 增量（按增量字段水位轮询）、`CDC` 变更数据捕获（读数据库日志）。前两种都是「按字段轮询拉取」：捕获不到物理删除、要求存在单调递增字段、延迟受 cron 粒度限制。CDC 顺流读日志没有这三个限制，但**强依赖源库配置**，因此必须探测通过才允许选。
- **能力探测是独立 SPI**：`CdcCapabilityProbe`（`com.chua.starter.datapool.support.spi.cdc`，SPI 名 `cdc-capability-probe`），实现必须由 `CdcCapabilityRegistry.probe(row, connection)` 按数据源类型路由取用，不得在 Controller/前端硬编码「支持哪些库」。新增数据库支持 = 新增一个实现 + 索引一行。
- **台账开关先于库能力（2026-12-10 定版）**：`datasource_info.datasource_info_cdc_supported` 是数据源负责人对该库的**显式授权**（愿不愿意让它被读变更日志），与「源库 binlog 条件是否满足」是两件事。`CdcCapabilityRegistry.probe` 在 `row == null` 判定之后**先查这个开关**：未为 1 直接返回 `unavailable("该数据源未开启 CDC 支持")` + 修复建议（去数据源中心勾选）。因为探测与执行都走同一个 `probe`，这一个门同时拦住「配置」与「运行」两条路径；不要在前端或 SyncTaskService 里另写判断。台账开关由 `POST /ms/datasource/{id}/cdc-supported`（`DatasourceService.toggleCdcSupported`，Calcite 合并源拒绝）与数据源表单的「支持 CDC 变更捕获」开关维护；`DataSourceVO/DTO` 用 `cdcSupported` 字段，`DataSourceServiceImpl` 保存时归一为 0/1。
- **补列必须递进 init 版本**：`CREATE TABLE IF NOT EXISTS` 对已存在的表不加列，所以加 `datasource_info_cdc_supported` 这类列时，除写进建表语句外还要在 init 文件里加 `information_schema` 守卫 + `PREPARE/EXECUTE` 动态 DDL，**并把文件改名递进版本**（V3.2 → V3.3）让存量库重跑；只改文件内容不改名时，FlywayLike 按「脚本名 + 版本」记账会直接跳过。
- **界面文案不要写「实时」**：CDC 执行是「有界窗口」（见下节），不是常驻监听；同步向导的选项/提示一律写「按轮续读变更日志」。前端另有一条「未勾选台账开关」的前置警示（`cdcNotEnabledOnSource`，按探测 detail 文案判定），保存校验里对同一情形给出去哪开启的具体指引。
- **接口契约是只读探测**：不得建复制连接、不得订阅、不得改源库配置；允许 `SHOW VARIABLES` / `SELECT`。连接失败也**不抛异常**，返回 `available=false` 并把原因放进 `reasons`——界面本就要展示「为什么不可用」。
- **结果必须同时给原因与修复建议**：`CdcCapability` 的 `reasons`（当前缺什么）与 `hints`（怎么补）分开，`checks` 逐项给实际值/期望值。只说一句「不支持」用户无法自助修复。
- **MySQL 的判定四项缺一不可**：`log_bin=ON`（没日志可读）、`binlog_format=ROW`（STATEMENT 记录 SQL 语句而非行前后像）、`binlog_row_image=FULL`（MINIMAL 只记被改列，UPDATE 还原不出整行）、账号具 `REPLICATION SLAVE/CLIENT`（binlog 客户端按复制身份注册）。四项查的是 `SHOW VARIABLES` 与 `SHOW GRANTS`，实测 194 全部满足（309ms）。
- **PostgreSQL 必须诚实标注未实现**：`wal_level=logical` 与 `rolreplication` 能被探测，但仓库**没有 pgoutput/wal2json 解码器**，探测通过也只代表源库具备条件。`PostgresqlCdcCapabilityProbe` 因此恒定返回 `available=false` 并写明「捕获实现待接入」，不得给出乐观结论。
- **端点**：`GET /ms/monitor/datasync/cdc-capability?datasourceId=`（与同步任务同前缀）。数据源不存在返回业务错误；建连失败也返回 200 + `available=false`，不抛 500。
- **前端入口在同步向导的「同步模式」下拉**：仅 `sourceType=JDBC` 时出现 CDC 选项；未探测通过时该选项 `disabled`，旁边有「CDC 能力检测」区块展示结论/原因/建议/逐项检查。**换源必须作废旧结论**（不同库 binlog 配置可能完全不同）。
- **实现类与接口同包时不要重复登记索引**：`ServiceProvider` 会同时经「索引登记」与「SamePackageServiceResolver 同包扫描」两条路径发现实现，导致每个实现被解析多次（实测 `DatasourceConnector` 4 个实现解析成 12 个定义、CDC 2 个实现解析成 6 个）。取用方只取第一个命中项，重复本身无害，但**不要用「解析到的实现数量」做断言**，要按去重后的实现名判定。这是既有现象，不是 CDC 引入的。
- **台账类型是 `jdbc` 不是 `mysql`**：线上数据源基本都登记为通用 `jdbc`，探测实现必须放行 `jdbc` 并用**连接本身**（`DatabaseMetaData.getDatabaseProductName()`）判断产品族；不属于自己那一族时返回 `null`，让注册表继续交给下一个实现（返回 `unavailable` 会抢答，导致 PostgreSQL 之类的数据源被误判成「不支持 CDC」）。2026-12-09 实测：只认 `mysql` 时页面上任何真实 MySQL 源都永远探测不到 CDC。
- **「连不上」不能说成「不支持」**：`connection == null` 时直接返回 `unavailable("无法建立连接，CDC 可用性未知")` + 「先测试连接」的建议；不要为了「让下一个实现接手」而返回 `null`，否则兜底文案会变成「当前数据库类型（jdbc）暂不支持 CDC」，用户会去查 binlog 而不是先修连接。
- **向导第①步会先真读一次源**：源不可达时 `validate-source` 直接拦在第①步，进不到第②步的 CDC 检测区，所以「探测不可用时的警示面板」无法用死数据源在浏览器里造出来；该分支以接口证据为准（`/cdc-capability?datasourceId=` 返回 `available=false` + reasons + hints），别声称已做浏览器验收。

### CDC 执行语义（2026-12-09 定版，2026-12-10 SPI 化）

- **执行是「有界窗口」而不是常驻监听**：本服务的执行模型是定时触发一次、跑完出结果（要写运行日志、发 Hook、回写状态），常驻线程没有归属的执行记录与停止入口。CDC 每轮从上次位点续读，**静默 1.2s / 单轮 15s / 无事件 4s** 任一满足即停并回写位点，下一轮（cron 或手动）继续。
- **首轮引导顺序不可颠倒**：先 `capture.readPosition(conn)` 记位点、再做全量快照、最后回写位点。反过来（先快照后取位点）会把快照期间提交的变更落在位点之前，永久丢失。快照未全部成功时不回写位点，下一轮重新引导（重复快照安全，不会漏）。位点读不到时（实现返回 null）明确报「该采集器无法做首轮引导」，不静默跑。
- **位点复用 `ms_sync_task_last_seq`**，格式由采集器决定（MySQL 是 `binlog文件名:位点`，其它库可以是 LSN 串）；与增量水位互斥（一个任务只有一种模式），跨模式切换必须清空，否则会把一方进度当成另一方起点。
- **删除按目标主键**：DELETE 事件只有旧像，必须用目标表主键精确删除；UPDATE 一律「先删旧像再写新像」，主键变更不会留下幽灵行。目标表无主键或主键列不在字段映射里 → 保存/执行直接拒绝，不产生重复行。
- **写入必须幂等**：CDC 是至少一次投递（断点按事件成功后回写，重启最坏重复消费），只能配 `UPSERT`/`REPLACE`；`INSERT` 会写重复行、`OVERWRITE` 会毁数据。
- **缓冲必须保持事件原序**：`CdcRowApplier` 用有序操作列表、只把**相邻同类**合并成批量提交。若把删除和写入分成两轮（先删后写），同批里的 DELETE 会因行还没写进去而匹配 0 行，最终留下本该删掉的行（2026-12-09 194 真实 binlog 端到端探针实测捕获并已修复）。
- **按表捕获，源 SQL 的 WHERE 不参与**：变更日志只有行变更、没有查询语义；需要条件同步时用增量模式。源 SQL 必须能解析出唯一主表（只认 `FROM 库.表`），子查询/UNION 直接报可读错误，不猜表。
- **采集器统一走 `PassiveCollector`（2026-12-10 定版）**：CDC/MQ 实现 `com.chua.datalake.support.spi.collection.PassiveCollector`（在 `datalake-sink-starter`），SPI 名分别是 `debezium` / `mqtt-v5`；`CollectorManager`（`datalake-starter`）通过 `ServiceLookup`（SPI/OSGi/ObjectContext/Spring）发现、去重、启停，业务代码不 import 具体实现。**`CdcCapture` 已删除**，不要再新增按数据库产品路由的采集 SPI。
- **CDC 用 Debezium 多库实现**：`utils-support-debezium-starter` 的 `DebeziumPassiveCollector`（datalake）与 `DebeziumPolledDirectory`（datapool）都基于 Debezium Engine；已声明 mysql/postgres/oracle/sqlserver connector，MySQL 需 `FileSchemaHistory`，位点由 `DebeziumOffsetStore` 管理。`datalake-cdc` / `datalake-mqtt` 已删除；datapool 直接使用 common 的 `PolledDirectory` + debezium-starter，**不依赖 datalake 模块**。
- **不要把 CDC/MQ 塞进 `PolledDirectory`**：它是「常驻监听目录/数据源、事件回调」的 SPI（FTP/SFTP/syslog），CDC/MQ 用 `PassiveCollector`（start/stop + handler + mapping）。
- **Debezium 3.6.3 真实链路三条硬约束（2026-12-11 实测，194 MySQL binlog 20/20 + 19/19）**：
  - **kafka-clients 必须 4.3.x**：Spring Boot 4.2 的 BOM 把 Kafka 钉在 4.4.0，而 Debezium 3.6.3 仍引用 `org.apache.kafka.common.utils.Sanitizer`（4.4.0 已删除）→ 引擎初始化即 `NoClassDefFoundError`。utils 根 POM 用 `<kafka.version>4.3.1</kafka.version>` + `kafka-clients/connect-*` 的 DM 单源统一；只改 kafka-clients 不改 `connect-*` 仍会混版本。
  - **配置归一只有一个入口**：`DebeziumConnectorDefaults`（`utils-support-debezium-starter`）负责 `schema_only→no_data`、`schema_only_recovery→recovery`（3.x 旧值会被校验拒绝）、MySQL 缺省 `database.server.id`（3.x 必填，按库名派生）、`db.*→database.*` 映射（调用方显式给 `connector.class` 时包装层不会走缺省分支，不映射就报 `database.hostname` 未设置）。三处包装（`DebeziumPolledDirectory` / `DebeziumPassiveCollector` / datapool `DebeziumCdcSupport`）都走它，不要各写一份。
  - **事件是 `{schema,payload}` 信封**：解析 `op`/`source`/`before`/`after` 必须取 `payload` 节点，直接读根节点会得到空 op/表名，表现为「引擎正常但一条事件都不投递」；引擎还必须挂 completion callback（`DebeziumEngine.Builder#using(CompletionCallback)`）把 `running` 置 false 并上报错误，否则连接失败时调用方只看到 `running=true` 却永远收不到事件。`PassiveCollector.getStatus()` 必须含 `position`（契约要求），只给 `offset` Map 时宿主读不到位点。
- **部署侧依赖**：`utils-support-debezium-starter` + `debezium-connector-mysql`（以及实际数据库对应的 connector）；部署壳缺它们时执行 CDC 会 `NoClassDefFoundError`（能力探测不受影响，所以「探测通过」不等于「能执行」）。**缺依赖也必须进同步日志（2026-12-11 修复并已发 194）**：`executeClaimed` 的 catch 覆盖 `Exception | LinkageError`，`NoClassDefFoundError` 会以「执行失败：…」连同堆栈写进运行日志，接口返回 HTTP 200 + `status=FAILED`，不再是 500 且日志无原因。注意 Debezium 3.6.3 的 MySQL 运行集需要 `kafka-clients 4.3.1`，与宿主现有 3.9.0 同放 `lib\*` 会重复类，补运行库前先做版本隔离。**194 实测不可直接补（2026-12-11）**：补齐 MySQL 运行集（20 jar）+ `jackson-module-blackbird` + kafka 4.3.1 后 Debezium 能启动、首轮快照正常，但续读时 8082 进程直接消失（无 hs_err，8GB 高 commit），已全部回滚（lib 回到 691 jar、kafka 3.9 恢复）；要启用 CDC 需独立/更宽的宿主或单独进程与内存预算。

## 联动下拉加载反馈（2026-12-10 用户反馈定版）

- **选择数据源后表清单要连库拉取（几秒），必须有加载反馈**：同步向导早先没 loading 也没提示，用户以为没数据反复点开。定版：源/目标两下拉**各自独立** loading 计数（`sourceTablesLoading` / `targetTablesLoading`，不能共用），`el-select` 补 `:loading` + `:no-data-text`，并在**输入框 `#prefix` 放 `ReIcon Loading` spinner**（`:loading` 的空态文案会被下拉盖住，输入框侧的旋转图标才是「看得见的动画」）、下方 `.st-hint-loading` 文字提示；`prefers-reduced-motion` 下关动画。
- **取证踩坑（真实踩过）**：Playwright `click` 默认等元素稳定，spinner 一直在转 → 探针必须 `force: true`；截「加载中」帧只延迟**表清单**请求（`/ms/monitor/db/tables`），延迟 `/ms/monitor/db/*` 会连 databases 一起拖住；且只延迟「第一个请求」会被页面加载期其它 `/db/*` 吃掉——按 URL 精确匹配 `/db/tables` 并每次都延迟。

## datapool 中间件客户端口径（2026-11-28 定版）

- **datapool 只留契约消费方，不留客户端实现**：Controller / Service 接口 / VO / 纯展示逻辑在 datapool；ZooKeeper、MongoDB、SkyWalking 的实现分别落 `utils-support-zookeeper-starter`、`utils-support-mongodb-starter`、`utils-support-skywalking-starter`，经 `ServiceProvider` 按名取用（`zookeeper` / `mongodb` / `skywalking`）。
- **契约落点**：ZK/Mongo 契约（`*ManageProvider` + record）在 `utils-support-datasource-starter` 的 `com.chua.datasource.support.middleware.{zookeeper,mongodb}`；SkyWalking 复用 `utils-support-common-starter` 的 `OtnlEngine` + `OtnlBackend`（`configure` 是默认方法，地址变更由实现作废自己的缓存）。
- **不装即降级**：`ServiceProvider.getExtension` 未命中静默回落 `getDefaultImpl()`（通常 null），取用方必须判 null 并抛 `MiddlewareNotInstalledException`，控制层转「功能未开放」的业务错误，不能抛 500、也不能给出演示数据。
- **datapool 不声明这三个实现**，按需引入或 OSGi 后装；因此 8082 宿主上 ZK/Mongo/SkyWalking 页面默认提示未开放属预期，要开就装对应 starter。
- **`spring-support-datasource-starter` 的文件库引擎适配（`H2EngineAutoConfiguration` / `SqliteEngine*Endpoint`）依赖 `utils-support-h2-starter` / `utils-support-sqlite-starter`，必须声明为 `provided`**（与 druid/hikari/seata 同口径）：`compile` 会把 H2/SQLite 传递给所有消费方，违反「生产模块不携带 H2、SQLite」。

## 数据库统一接口契约（2026-11-30）

- `GET /v1/db`、`POST /v1/db`、`DELETE /v1/db/{db}`、`POST /v1/db/{db}/sql`、`POST /v1/db/{db}/sql/batch`、`GET /v1/db/{db}/schema` 由 `spring-support-datapool-starter` 提供；`{db}` 是数据源服务器内的物理库名，`datasourceId` 是运行时 DataSource Bean 标识，空值使用默认 Bean，不读取数据源台账。
- `GET /v1/db/_meta/sources` 列举当前进程运行时注册的 DataSource Bean（使用 `_meta` 段避免与名为 `sources` 的物理库冲突）。运行时目录契约在 common，实现由 datasource starter 提供，datapool 不直接依赖具体注册表；旧 `/ms/monitor/db` 控制台仍保留台账 ID 语义。
- 统一查询接口还包括 `GET /v1/db/{db}`（库信息）、`GET /v1/db/{db}/tables`（表/视图）、`GET /v1/db/{db}/tables/{table}`（DDL/列/索引/外键聚合）、`GET /v1/db/{db}/tables/{table}/data`（分页与筛选），全部复用既有控制台元数据与 `DbFilter`，不另写表结构或数据查询实现。
- 列表、SQL 与结构查询复用 `DbConsoleController` / `DbSchemaService`，不得在 datasource 模块再复制数据库管理业务；`maintenance` 合同未明确前不实现。
- 临时数据库账号通过 `properties.username/password` 传递：POST 放请求体，GET/DELETE 优先用 `X-DB-Username` / `X-DB-Password` 请求头，避免口令进入 URL 与代理日志。凭据不落台账、不进共享连接池、不出响应。
- 当前没有平台用户到数据库账号的授权映射，可见库以本次 JDBC 账号的元数据结果为准；创建/删除要求 `admin`，删除当前连接 catalog/schema 对应库时拒绝。

## datasearch 业务归属与冗余判定（2026-11-28）

- **`spring-support-datasearch-starter` 保留，不冗余**：它提供 `/v2/weather`、`/v2/holiday`、`/v2/exchange-rate`、`/v2/ip`、`/v2/location`、`/v2/typhoon` 六组公共数据接口，以及 `CreditQueryProvider` SPI 和对应 provider；account 等模块有 116 处对其 credit 契约/模型的真实引用，删除会直接破坏余额试查能力。
- **它与 `DbConsoleController` 不是重复实现**：数据库 Web 管理器归 `spring-support-datapool-starter`（`/ms/monitor/db`），datasearch 不查业务库、不承载 SQL 控制台；两者只是名称相近。
- **公共查询唯一实现（2026-12-01）**：`/v2/holiday/get`、`/v2/ip/lookup` 统一由 datasearch 提供；common-service 显式依赖 datasearch，历史控制器只删除重复方法，保留节假日同步和 IP 黑白名单管理。monitor 不再保留按 Bean 名删除其它业务控制器的 `DatasearchConflictResolve`。**管理动作不占用公共前缀**：节假日同步在 `GET /v2/holiday-manage/sync`（common-service），IP 黑白名单在 `/v2/policy/ip-bw/**`（common-system，与 `/v2/policy/account-bw` 对齐）。
- **tshark 存储分层（2026-12-01）**：报文按会话写 SQLite（`TsharkSqliteSourceRegistry` 建表含全部 30 列），MySQL 只存 `ms_tshark_session`；`V1.0__init_all_tshark.sql` 仍创建的 MySQL `ms_tshark_packet` 是遗留表（实体比它多 16 列），任何绕开 `withPacketDb` 的 mapper 调用都会 `Unknown column`，新增代码不得直查 MySQL 报文表。

## monitor 混入业务归口（2026-11-28）

- 主机文件/网卡/画像/系统运维、维护计划、服务节点与操作日志、服务节点发现归 `spring-api-support-common-server-starter`；monitor 只保留指标历史、告警、采集调度与 Agent 心跳侧副作用。
- 文件桶资产与文件网关装配归 `spring-support-filesystem-starter`；Redis 数据源管理归 `spring-support-datapool-starter`。APM 模块已整体删除（2026-12-11）：不再提供 APM 操作日志与 `/api/apm/**`，链路追踪改由 `spring-support-logger-opentelemetry-starter` / `spring-support-logger-skywalking-starter` 提供。
- `SystemRedisKv` 旧端点与 common-system 的 `/v2/cache/**` 重复，已删除；应用自身 Redis 管理不再放进 monitor。
- monitor 业务模块整体迁入 `spring-api-support-common-parent/spring-api-support-common-monitor-starter`，API 侧 `spring-api-support-monitor-starter` 只做部署装配。

## 供应商并发准入（2026-11-30 定版）

- 并发名额按 `provider_id` 共享，所有权在**客户端边界**：`AccountChannelChatClientService` 的 OAuth 与普通两路装配都经 `AccountChannelConcurrencyService.wrap(...)`；模型、Key、同步/异步/流式/Agent/原生工具调用共用同一份计数。
- 限流数值只由 `AccountChannelLimits` 解析：`extra.provider_limits.declared` → `extra.limits_manual` → 表单 `max_concurrency` / `requests_per_minute`；`model_concurrency` 不参与供应商级闸门。ai 侧 `ModelClientResolver` 只消费同一实现，不得再写一套解析。
- 直接调用最多等 2000ms；路由组成员（`ModelClientResolver.buildRouterGroupMember`）`concurrencyWaitMillis(0)` 立即拒绝，交给路由组换成员。`LocalCapacityException` / 取消属于本地容量，不得计入上游冷却、失败计数或 502；外观层访问日志记 429。
- `AiChatFacadeServiceImpl` 不再持有并发租约，仅保留 RPM 闸门（`ProviderThrottle.tryAcquireRpm`）；流式取消 / 超时经 `ChatCall` 取消客户端并释放 Agent 私有资源。
- 运行态 `GET /api/providers/concurrency` 与 `/api/providers/{provider_id}/concurrency` 仅管理员可读，返回 `active` / `limit` / `waiting` / `unlimited` / `observedAt` / `scope`；`scope=process` 表示本 JVM 计数，不跨实例聚合。前端模型管理列表与详情按 15s 轮询，失败保留上次读数并标过期，不用 0 覆盖真实值。
- 生命周期契约在 utils：`ChatCall` 完成 / 失败 / 取消只结算一次，`ConcurrentChatClient` 对五参数流式入口与 `openCall()` 都负责准入与幂等释放；`SwitchingChatClient` 以成员 STOP / onComplete 为终态，返回方法不代表完成。

## 邮件域模块归属（2026-12-10 用户定版：邮件接口归 email-starter）

- **目标结构**：新建 `spring-support-email-starter`（parent 层，`com.chua.starter.email.support.mail`）承载邮件域全部能力（IMAP/POP3/MIME、附件与内联图、草稿/移动/标星/原文导出、临时邮箱、MailboxService 编排、`/api/accounts/{id}/mailbox/**` 端点）；`spring-api-support-common-account-starter` 以 **optional** 依赖引用并实现凭据契约；`common-message-starter` 移出 mail 包，只保留站内信/短信/模板/推送。
- **方向铁律**：email-starter 属 parent 层，**不得依赖任何 API 模块**。因此它不认识 `SysAccount`、`ManageAccountService`、`ApiResult/ApiException`；账号与凭据经 `MailboxCredentialResolver`（`find/list/resolveDefault/secret`）与 `MailboxAccountView` 取得，错误抛 `MailboxException(code,message)` 由上层翻译。
- **已落地（第一阶段，编译通过）**：模块 pom、根 POM `<module>` 与 `dependencyManagement` 条目、三个契约类（`MailboxAccountView` / `MailboxCredentialResolver` / `MailboxException`）。`mvn -o -q compile -pl spring-support-email-starter` EXIT=0，根 POM `validate` EXIT=0。
- **未完成（第二阶段，必须整批做，禁止半迁移）**：28 个实现文件（253 KB）的搬迁与 `SysAccount → MailboxAccountView`、`ApiException → MailboxException`、`ManageAccountService → MailboxCredentialResolver` 替换；`EmailKindProvider` / `EmailAccountVerifier` 是 account SPI 适配器，留在 account 侧不搬；`SmsTemplateSync*` 属短信域，留在 message。
- **第二阶段已完成（2026-12-10，28 文件已整批搬迁，编译 `clean` 通过）**：
  - 全部邮件实现（`MailboxService` / `MailboxController` / 5 个 `AccountInboxProvider` 实现 / 3 个临时邮箱服务与客户端 / `TempMailController` / 数据类和 `EmailProbe`）已迁入 `com.chua.starter.email.support.mail`，message 侧只留 `EmailKindProvider`、`EmailAccountVerifier`（account SPI 适配器）与 `SmsTemplateSync*`。
  - **契约共 6 个**（都在 email-starter，全部由 account 侧实现）：`MailboxCredentialResolver`（`find/list/resolveDefault/secret` + 可选 `create/delete/secretRef/secretRefSecret`）、`MailboxAccountView`（record，附带 JavaBean `getXxx()` 以便既有调用点与序列化框架）、`MailboxException`（业务码替代 `ApiException`）、`MailboxResult`（`{success,data,msg}` 信封替代 `ApiResult`，前端 `unwrapResult` 两形状都认）、`MailboxAccountSelection`（替代 account 的 `AccountSelection` SPI）、`MailboxSendLogSink`（发送日志**落库归 message**，邮件侧只产出 `MailboxSendLogEntry`）。
  - **两条跨域写被拦下**：① 临时邮箱 `claim/destroy` 原直接调 `accountService.create/delete` 写 `sys_account` → 改为经 `MailboxCredentialResolver.create(MailboxAccountDraft)/delete` 表达意图，由 account 实现落库；② `sys_account_send_log` 写入原在 `MailboxService` 内直写实体 → 改为 `MailboxSendLogSink` 契约，实现 `MailboxSendLogSinkAdapter` 在 message 的 `sendlog` 包。
  - **account 侧新增两个适配器**：`manage/mailbox/MailboxCredentialResolverAdapter`（`SysAccount → MailboxAccountView` 映射、`getInternal` 系统级读取）与 `MailboxAccountSelectionAdapter`；`AccountAutoConfiguration` 是**白名单式扫描**（`includeFilters` + `useDefaultFilters=false`），新组件必须显式登记，否则静默不装配。
  - **email-starter 需要自己的自动配置**：宿主只扫自己的包（monitor 是 `com.chua.starter.monitor.host`），业务模块必须经 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册 `EmailAutoConfiguration`（内含 `@ComponentScan` 本模块包），否则 `MailboxController` 静默丢端点。
  - **SPI 索引按域拆分**：原 `...message.support.mail.AccountInboxProvider` 索引含 5 个邮件 + 2 个手机号实现；现邮件 5 条落 email-starter 索引，message 侧索引**改名为 `com.chua.starter.email.support.mail.AccountInboxProvider`** 只留 2 个 phone 实现（索引文件名必须等于接口当前 FQN，改名会静默失效）。
  - **API 根 POM 必须补 `dependencyManagement`**：API 仓不参与 parent reactor，`spring-support-email-starter` 缺版本条目会让 account / message 直接 `dependencies.dependency.version is missing` 构建失败。
  - **`clean` 会暴露历史缺失源码**：account 的 `SysLoginAccountServiceImpl`、message 的 `support/api`+`support/validation`（共 10 个文件）从未入库；`mvn clean compile` 必失败，恢复办法是按 AGENTS 口径从 `D:\maven-repo` 同名 jar `jar xf` 回 `target/classes` 建立增量基线后再 `compile`。
  - **同批补齐的还有两个丢失文件**：`com.chua.starter.common.support.message.AccountRealtimeEvent`（common-starter 的共享事件 record，account 监听器与 message 两个轮询器都引用；工作区与所有 jar 均无，仅 `temp/gw-prompt-accept/host` 有探针桩）已按契约签名恢复到 `spring-support-common-starter`；`com.chua.starter.common.support.user.{UserQuery,UserContact}` 仍缺失（仅 `SysMessageServiceImpl` 引用），属既有缺口，未臆造。
- **踩坑**：`spring-support-tshark-starter` / `spring-support-osgi-bundle-starter` / `spring-support-docker-starter` 三个目录的 `pom.xml` 曾缺失（只剩 `.flattened-pom.xml`），根 POM 报 `Child module ... does not exist` 导致任何 mvn 命令都失败；已用 `.flattened-pom.xml` 复回。

## 链路追踪模块边界（2026-12-18 用户定版）

- **`spring-support-trace-starter` 是 Spring 侧的追踪装配与查询模块**：MDC 过滤器（`MdcHandlerFilter`）、`TraceContexts`（按名从 utils 门户读来源写 MDC）、`/v2/trace/**`（按 traceId 查链路、检索、**服务链路图谱**、最近记录）全部归它；核心能力仍在 utils `utils-support-trace-parent`，本模块只装配与暴露。
- **`spring-support-logger-starter` 直接依赖 `spring-support-trace-starter`**，只保留日志采集/存储/KV/SSE 与 `/v2/logger/**`；不得再自带一份 MDC/上下文实现（本轮把 `TraceContexts`/`MdcHandlerFilter` 迁出 logger）。
- **接口归属**：链路类（spans / search / topology / recent）→ `/v2/trace/**`（trace-starter）；日志类（events / apps / stats / stream）→ `/v2/logger/**`（logger-starter）。两边返回结构保持同一信封（`ReturnResult`），前端只按「链路 / 日志 / 图谱」三个视图取数。
- **前端只有一个页面包 `@pages/trace`**（由 `pages/logger` 改名而来）：链路追踪、日志查看、服务链路图谱三视图同源同页，不再单独保留 logger 页与 apm 页。

## 提交

只提交自己的文件，避开其它会话的在途改动；`_tmp_cleanup/` 不参与构建。

## 模型指标：Artificial Analysis 富指标接入（2026-12-09）

- **两套 SPI 名字不同，不要混**：utils 层的 `com.chua.common.support.datasearch.pricing.spi.ModelMetricsProvider`（AA/modelsdev/openrouter/vercel，产出 `ModelDefinition`，此前只喂价格表）；spring 层的 `ProviderModelMetricsProvider`（产出 `ProviderModelInfo`，`SysAiModelMetricsService.syncAll()` 消费并落 `sys_ai_model_metrics`）。AA 的智能指数/基准分此前只进价格同步、没进指标表，导致模型雷达「推理/工具调用/多模态」维度全空。
- **桥接实现**：`spring-support-datasearch-starter` 的 `ArtificialAnalysisMetricProvider`（`@Spi` 名 `artificialanalysis`，同包扫描无需索引）按 SPI 名从 utils 取 AA 的 `ModelMetricsProvider`，把 `ModelDefinition` 转成 `ProviderModelInfo`（新增的 AA 字段见下）；首次查询触发 `syncFromOnline()`，之后走内存缓存，线上不可达回落 utils 内置快照。
- **`ProviderModelInfo` 已扩 AA 字段**：`intelligenceIndex` / `gpqaScore` / `aime25Score` / `mmmuProScore` / `tau2Score` / `lcrScore` / `elo` / `costPerTask` / `outputSpeedTps` / `latencyFirstTokenSeconds` 等（全部 Double，缺项 null 不当 0）。`ProviderModelInfos.merge` 与 `ProviderModelMetrics.metricsOf` 已同步补齐；`SysAiModelMetricsService` 的 `toEntity`/`buildSyncUpdate` 已写入这些列。
- **`ProviderModelMetrics.all()` 改为按折叠键合并**（原 `putIfAbsent` 原始 id 去重会把 AA 与 models.dev 的同模型拆成两行、丢弃 AA 富指标）。实测：`all()` 3318 模型，其中 **87 个带 AA 智能指数**。
- **AA 页面结构 2026-12 已变，旧正则全失效**：锚点由 `\"model\":{\"slug\":\"` 改为 `\"model\":{\"`（新结构 `"model":{"release":{"slug":...}`）；基准分在 `"scores":{"mmmu-pro":..,"aa-briefcase":..}` 用连字符键（不是 `mmmuPro` 驼峰）；速度/延迟在 `"performance":{"outputSpeed":..,"timeToFirstToken":..}`（不是 `medianOutputTokensPerSecond`）；`creator` 在模型记录内部、无 `id`（`"creator":{"name":"MiniMax","logo":...}`）。解析走「先 `replace("\\\"", "\"")` 反转义再普通 JSON 键匹配」最稳。
- **必须经代理**：本机直连 `artificialanalysis.ai` 不通，`syncFromOnline` 前设 `HTTP_PROXY/HTTPS_PROXY=http://127.0.0.1:7897`。

## Inferbase（api.inferbase.ai）：余额与价格均无 API（2026-12-10 实证）

- **形态**：OpenAI 兼容路由网关（`/v1/chat/completions`、`/v1/models`、`/v1/responses`、`/v1/messages`，`inf_` 前缀 Key），模型 153 个、`auto` 智能路由真实可用（实测路由到 `zai-glm-5-3-flash:fp4`）。
- **余额：文档承诺的端点在本部署不存在**。官方文档（`/docs/api/keys-and-usage`）列了 `GET /credits` / `GET /credits/transactions` / `GET /usage`（"API key or session"），但 `api.inferbase.ai` 上 `/v1/credits`、`/v1/usage`、`/credits`、`/keys` 及十余个变体**全部 404**（FastAPI 风格 `{"detail":"Not Found"}`）；站点 `inferbase.ai/usage` 200 但是营销页。**不要按文档口径写余额实现**——等它真正上线或走会话 Cookie（Portal）才能读。
- **价格：无任何机器可读来源**。`/v1/models` 条目只有 `id/name/owned_by/supported_parameters`，加 `include=pricing` 等参数无效也不报错；模型页/对比页/定价页（RSC 数据）**不含 per-model 价格字段**（站点只有 plan 定价：Free 每月 5000 请求、Pro $25/月含 $10 额度）。
- **唯一真实价格线索在 chat 响应里**：`routing.alternatives[].price_per_1m`（实测 `zai-glm-5-3-flash` = 0.308 USD/1M），但它只覆盖该请求路由考虑过的候选（本次仅 2 个），不是价目表；文档的 `max_cost_per_1m_tokens` / `model_pool` / `optimize` 参数在当前部署**全被 422 `extra_forbidden` 拒绝**（部署落后于文档一代），不要按新参数写客户端。
- **接入结论**：余额与价格两栏只能标「上游未提供」——不猜、不用 `routing.alternatives` 的抽样价当价目表灌库。
- **渠道已建（194 实测）**：`provider_id=inferbase`、`platform=inferbase`（无模板、无专属 SPI，走通用 openai 协议）、`base_url=https://api.inferbase.ai/v1`、`auth_scheme=api_key`、`extra.protocol=openai`；`POST /api/providers/{id}/models/import-all` 真实回拉 153 个模型（证明凭据与地址可用）。
- **坑：该站不能用 `import-all` 的落库结果**。非 web 目录的模型键走 `batchModelName`（`name` 优先、`id` 兜底），而 inferbase 的 `/v1/models` 恰好 `id`=可调用名（`auto` / `baai-bge-m3` / `bfl-flux-1-dev`）、`name`=展示名（`Inferbase Auto - Smart Routing`）——一键导入会把展示名写进 `model` 列，153 条全部不可调用；更麻烦的是去重键也是 `model`，重复点导入只会再插一批同义垃圾行。
- **正确落库口径**：逐条 `PUT /api/provider-models`，`model=<上游 id>`、`alias=<上游 name>`（前端 `displayName = alias || 模型 id`，`ModelSelectorPanel` / `ChatInput` / `ModelInfoCard` 都优先 alias）；`enabled` 的默认语义与 `import-all` 一致，仅开 `auto`，其余留给用户在模型开关里挑。194 现状：153 行、`WITH_ALIAS=153`、`FINAL_ENABLED=1`。
- **未实测项**：控制台里用 `inferbase:auto` 发起真实对话（会往共享实例写会话数据，未执行）；余额/价格面板在该渠道按无数据展示。

- **`/api/usage/token` 必须带尾斜杠**：无尾斜杠回 **301** 跳 `/api/usage/token/`，而 `CreditHttp` 不跟随重定向、按 3xx 直接判失败。`NewApiCreditQueryProvider` 的路径固定写成 `/api/usage/token/`。
- **令牌层额度 ≠ 账户余额**：令牌开了「无限额度」时 `data.total_available` 恒为 0，真实余额在**同一响应的账户层** `data.user_quota.total_available`（实测某站 token 层 0 / 账户层 10000000）。只读令牌层会把有余额的站点显示成 0 元。定版：**优先账户层**，账户层缺失才回落令牌层；`extra.scope` 记 `user` / `token` 以便排障。
- **换算比例取站点自己的 `quota_per_unit`**（`GET /api/status` → `data.quota_per_unit`，缺省 500000 = 1 USD），不是固定常量；比例读不到只回落默认值、不阻断余额读数。
- **base_url 三种写法都要能用**：站点根地址、带 `/v1`、带 `/api` 都会被剥掉后缀再拼接口路径（`/api/usage`、`/api`、`/v1` 依次剥），因此渠道里填 `https://host`、`https://host/v1`、`https://host/api` 都落到同一读数。
- **站点识别**：new-api/one-api 系走 `/api/status` 指纹（`success=true` + `data.version`）自动认出，或渠道 platform 直接写 `newapi` / `new-api` / `oneapi` / `one-api` 跳过探测。

- **价格（2026-12-09 补）**：`NewApiPricingSource` + `NewApiPricingProvider`（SPI 名 `new-api`，`provider.spi.impl`）+ `META-INF/services/com.chua.starter.datasearch.provider.spi.ProviderPricingProvider` 一行登记。价目表在 `GET /api/pricing`（**无需 Key**），换算比例在 `GET /api/status` 的 `data.quota_per_unit`（缺省 500000）。公式（new-api 额度模型推导，已用合成样本核验）：`每百万输入 = model_ratio × group_ratio × 1e6 ÷ quota_per_unit`、`每百万输出 = model_ratio × completion_ratio × group_ratio × 1e6 ÷ quota_per_unit`；`quota_type=1` 且 `model_price>0` 的产出 `unit=request`（USD/次）。`query()` 恒空——中转站价格是每站一份的倍率表，无跨站通用规则，只在「同步价格」时 `refresh()` 实时抓。
- **占位价必须拒绝写入**：中转站价目表是站主自填的，可能整表未配置。实测某站 14 个按量模型**共用同一倍率 37.5**（折算全部 $75/百万 token，连标的「免费」模型也是）、164 个按次模型全 0。`parse` 检测「按量模型 ≥3 且倍率只有 1 种」即返回失败原因（`ProviderPricingRefresh.fail`），宁可不写也不写假价；该失败在同步结果里以 `pricing_error` 原样透出。

## Coarena 接入：每日额度口径 + 布尔 capabilities（2026-12-09）
- **Coarena（coarena.ai）不是现金钱包，是「每日美元额度」**：Model API 为 OpenAI 兼容网关（`https://coarena.ai/api/v1`，同一把 `coa_` Key 也可走 Anthropic 兼容的 `/api`）。免费档每天给固定美元额度（实测 1 USD/天），用满回 **402 `payment_required`**，报文点名免费档四款模型（GPT-6 Luna / Gemini 3.8 Flash / DeepSeek V4.1 Flash 1017 / Ergo 1.0）；买 credits 后全部模型可用，余额在 `/api/v1/credits`。
- **额度读数聚合三个官方端点**（真实 Key 实测全部 200）：`/api/v1/limits` 取 `data.usd_per_day`（每日额度）、`data.today.left_usd`（当日剩余）、`data.today.used_usd`（今日已用）、`data.today.resets_at`、`data.requests_per_minute_key` / `data.concurrency`；`/api/v1/credits` 取 `available_usd` 与 `plan`；`/api/v1/key` 是本 Key 用量兜底。实现 `CoarenaCreditQueryProvider`（`@Spi("coarena")`，datasearch 的 `credit/spi/impl`）。**`parts[0]` 必须是「剩余」语义**（页面按 剩余÷(剩余+已用) 画进度条）；算不出剩余时走 `CreditResult.okData` + extra 专属视图，**不能把「已用」当余额**。
- **候选链与官方站点判定**：`isCoarenaProvider`（platform 含 coarena/coasty 或域名 coarena.ai）→ 候选链前置 `coarena`；`creditLevel` 的「已收录」分支要带上它，否则会被「官方站点未收录」拦下、面板永远不发请求。
- **Coarena 的 `/api/v1/models` 用布尔形态的 `capabilities`**（`tools` / `vision` / `reasoning_text` / `json_schema` 是真布尔，不是字符串数组），旧的 `containsText(capabilities, …)` 数组口径读不到，工具调用与图片输入能力会整片漏。已在 `HttpChatClientIndicator#parseModelMetrics` 补布尔口径，用 `markTrue`（只在 true 时置位，false 与「上游没给」同义，不用它覆盖别处已置的 true）。
- **Coarena 价格是「每 Token 美元」**（如 `prompt: "0.00000018"`），`perMillionHeuristic` 的阈值 0.0001 会正确换算成每百万 0.18 USD——通用启发式即可覆盖，无需平台特例。
- **目录元数据**：`context_length` / `max_completion_tokens` / `max_input_tokens` 都被通用口径识别；`ergo-1-0` 的 `capabilities.vision=false` 是真实值（该模型不支持读图），断言「图片输入全量命中」必假红。
- **前端**：模板 `model.constants.ts` 的 `coarena` 条目（协议 openai、地址 `https://coarena.ai/api/v1`、Key 页 `https://coarena.ai/account/api/keys`）、分类归「聚合中转」；图标 `providerIcons.ts` 的 `coarena: 'coarena.png'`（官方 PWA `icon-512` 裁切去白底，深色主题靠 `MONO_DARK_ICONS` 反色）+ 域名/名称品牌解析；余额面板 `ProviderCreditPanel.vue` 的 `coarenaView`（extra.mode=coarena）分开展示「每日额度」与「付费余额」，不混成一个余额。
- **探针**：`temp/coarena-probe/`（`CoarenaChainProbe` 5 项链路断言、`CoarenaModelsProbe` 目录断言、`CoarenaMetricsProbe` 指标解析断言），真实 Key 全 PASS。

## MCP 服务端模块（2026-11-30 定版）

- **传输与业务适配分层**：本仓 `spring-support-mcp-starter` 只做通用传输与工具契约（进程内 streamable-HTTP 端点、`McpToolContributor` / `McpToolDefinition` / `McpToolArguments` / `McpSchemas`、结果序列化与错误转换）；服务器资产工具定义已并入 API 仓 `spring-api-support-common-server-starter`（`com.chua.starter.server.mcp.support.*`，不再保留独立 server-mcp 坐标），业务一律经 `ServerManageService` 与 `SipServiceManager`，不得触达 `ServerNodeRegistry`、mapper 或表。
- **不另起进程、不含容器**：传输实现是 SDK 的 `HttpServletStreamableServerTransportProvider`（本身是 `HttpServlet`），用 `ServletRegistrationBean` 挂到宿主容器；库模块因此只声明 `spring-boot-autoconfigure`（会带入 `spring-boot` 的 `ServletRegistrationBean`）与 MCP SDK，不声明 `spring-boot-starter-web`。
- **默认关闭**：`plugin.mcp.enabled` 默认 false，开启后端点默认 `/mcp`；`plugin.mcp.auth-token` 非空时要求 `Authorization: Bearer <token>` 或 `X-MCP-Token`，校验失败返回 401（`ServerTransportSecurityException`），令牌比较用 `MessageDigest.isEqual`。
- **JSON 映射器必须显式构造**：`new JacksonMcpJsonMapper(JsonMapper.shared())`。SDK 默认走 `ServiceLoader` 找 `McpJsonMapperSupplier`，在 fat jar 嵌套 jar 结构下枚举不到，端点会直接启动失败。
- **自动配置条件坑**：`@ConditionalOnBean` 在自动配置解析期读不到用户 `@Bean` 方法定义（会把已存在的业务服务误判为缺失），因此业务服务一律用 `ObjectProvider` 延迟到收集工具清单时再判断，缺失则贡献空列表；不要改回 `@ConditionalOnBean`。
- **工具清单**（8 个）：`server_node_list` / `server_node_detail` / `server_node_start` / `server_node_stop` / `frp_rule_list` / `frp_rule_push` / `frp_rule_revoke` / `sip_service_status`。查询类标 `readOnlyHint`，撤销标 `destructiveHint`；工具名全局唯一，重名在构建 `McpSyncServer` 时直接抛异常。
- **结果口径**：`ReturnResult` 成功取 `data` 交给客户端，失败抛带业务码的异常 → `isError=true`；不要返回空壳成功信封。`SipServiceManager` 为只读状态新增了 `getControlPort()` / `getProviderCount()` / `getPendingTunnelCount()` / `getProviderServices()`，只读遥测，不允许扩大为启停入口。
- **验收探针**：`temp/mcp-accept/host`（Spring Boot + Tomcat + 真实 MCP 客户端 + 真实 FRP/SIP 节点）。`probe.host1.McpAcceptHost` 验证鉴权/握手/工具清单/SIP 中继真实状态（9/9）；`probe.tools2.ServerToolsHost` 验证 H2 + MyBatis-Plus 下节点查询/启停与 FRP 规则下推/撤销全链路（13/13）。探针依赖 common-server 已 `install` 到本地仓；改代码后先 `mvn -o clean install -pl ...` 再跑。
- **部署**：端点默认关闭，宿主引入 `spring-api-support-common-server-starter` 并配置 `plugin.mcp.enabled=true` 即生效；不要把 MCP 端点与既有业务端口绑定，也不要在 194 上新增常驻 JVM。
- **194 部署现状（2026-11-30）**：8082 已切到 `spring-support-monitor-starter-4.0.0.51-exec-mcp-legacy-20261130.jar`，启动日志确认 `/mcp`、7 个工具、Bearer 鉴权；回滚锚点 `D:\monitor\monitor.args.bak-mcp-legacy-20261130`（原 jar 未改动）。该宿主是 2026-11-29 构建：服务器业务仍是 `com.chua.starter.monitor.support.*` 且无 SIP，因此部署的是按旧包布局编译的临时变体（`D:\ops\mcp-deploy\spring-support-server-mcp-starter-4.0.0.51-legacy.jar`，**不在仓库**）；仓库正式模块仍面向 `com.chua.starter.server.support.*`，宿主重建后直接替换。**宿主 OAuth 白名单必须放行 `/mcp`**：命令行 `--plugin.oauth.whitelist[i]` 会整体替换宿主 yml 的列表，必须连同 `/ms/**`、`/v2/setting/default`、`/api/apm/*`、`/v2/setting/sso/providers` 一起给出（当前 monitor.args 已含 7 条）；宿主重建时应把 `/mcp` 直接写进其 yml 白名单，不再用命令行覆盖。
- **部署验证口径**：`POST /mcp` 无令牌必须 401、带 `Authorization: Bearer <token>` 的 initialize 必须 200；再用真实 MCP 客户端跑工具（`temp/mcp-accept/host` 的 `probe.remote.RemoteMcpProbe`，15/15）：节点列表/详情/启停、真实 `FrpClient` 连上 194 端口、规则下推/撤销、停止释放端口、未知节点返回 `isError`。测试节点用 `ms_server_node` 的 `mcp-probe-frp` 行（启用=0），验后删除；194 的 MySQL 账号文件用完立即删除。
- **边界场景实测（2026-11-30，`probe.remote.EdgeMcpProbe` 59/59）**：协议层——错误令牌/非 Bearer 401、`X-MCP-Token`、小写 bearer、尾斜杠与大小写路径不命中、非法 JSON 400、未知方法 -32601、未知工具 -32602、会话复用 `tools/list`、GET 无会话 400、DELETE 未知会话 404、OPTIONS 200 且不暴露工具数据、不支持的协议版本回落 `2025-11-25`、`notifications/initialized` 202、`ping` 正常、`tools/call` 缺参数返回 `isError`；工具层——中文/注入关键字、`page/size=0` 归一、size 封顶 500、缺参/非整数/超大 id、HTTP 节点与停止态节点被 FRP 工具拒绝、未知客户端/非法类型/端口 0/越界/缺 targetHost、大写 EXPOSE 归一、错误类型撤销、重复撤销、启停幂等、并发启停无异常；数据面——真实 `FrpExpose` + `FrpTunnelPort` 经该节点回环成功（下推规则本身是控制面：客户端需 `onRulePushed` 后自行注册本地服务，MCP 推送只保证规则送达）。
- **部署后冷启动**：8082 端口刚监听时 MCP 可能尚未完全就绪，SDK 客户端 initialize 会 20s 超时；以 `POST /mcp` 原始 initialize 返回 200 为就绪门，再跑客户端（重试即过）。宿主 GET `/mcp` 的独立 SSE 流头按首个事件才刷新，且中断该流可能使会话失效（SDK provider 行为），客户端不要把它当健康探针。
- **探针环境坑**：本机 `java-reaper` 会清理不在白名单端口的 java——保护关键字必须出现在**命令行**上（`-Dprobe.kind=mcp-server-probe` 作为真实参数，写进 `@argfile` 无效，命令行只显示 `@argfile`）。raw HTTP 测试要强制 `HttpClient.Version.HTTP_1_1`：h2c 响应带 `Connection` 头会让 JDK HttpClient 抛 `ProtocolException: Prohibited header name 'connection'`；SSE 响应用有界读取（首个事件后主动断开），不要 `BodyHandlers.ofString()` 等 EOF。
