# Spring Support Parent Starter

[![Java](https://img.shields.io/badge/Java-25-orange.svg)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.2-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![Maven](https://img.shields.io/badge/Maven-3.6%2B-blue.svg)](https://maven.apache.org/)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)

`com.chua` 的 Spring Boot 通用能力 starter 集合，覆盖 Web 公共层、数据源、缓存、队列、实时通信、文件、AI 训练、链路追踪、隧道与云服务。账号、服务器、AI 等完整公共业务位于 [API 仓库](../spring-support-api-starter/README.md) 的 `spring-api-support-common-parent`，不在本仓库重复实现。

这份 README 是整套 starter 的**使用者总览**，回答四个问题：

1. 这套东西的分层结构是什么，模块怎么分类；
2. 依赖怎么加、自动装配怎么发生、开关在哪里；
3. 每个模块一句话定位是什么，配置前缀怎么反查；
4. 版本与兼容性口径是什么。

REST 接口清单、Bean 字段明细、表结构、验收记录不在这里，见各模块自己的 `README.md`（[三、模块详解目录](#三模块详解目录)给出常用模块链接）。

> 版本：`4.0.0.51`；父 POM 继承 `spring-boot-starter-parent:4.1.2`（`spring.boot.version=4.1.2`），编译级别 Java 25。

**目录**

- [一、仓库定位与总体架构](#一仓库定位与总体架构)
- [二、模块全景](#二模块全景)
- [三、模块详解目录](#三模块详解目录)
- [四、快速上手](#四快速上手)
- [五、依赖与装配机制](#五依赖与装配机制)
- [六、配置前缀索引](#六配置前缀索引)
- [七、常见问题](#七常见问题)
- [八、版本与兼容性](#八版本与兼容性)
- [九、使用场景](#九使用场景)
- [十、扩展点](#十扩展点)
- [附录 A：文件在线预览](#附录-a文件在线预览能力矩阵) · [附录 B：GraalVM](#附录-bgraalvm-native-image-支持)

## 一、仓库定位与总体架构

每个 `spring-support-*-starter` 是一套**独立、业务完整**的能力单元：宿主引入依赖，Spring Boot 自动装配后即可注入使用，不需要 `@Enable*` 之类的额外开关注解。整体分层自上而下：

```mermaid
flowchart TB
    HOST["宿主 Spring Boot 应用<br/>按需引入一个或多个 starter"]
    subgraph STARTERS["spring-support-*-starter（通用能力）"]
        direction LR
        WEB["Web 公共<br/>common / oauth-client<br/>swagger"]
        DATA["数据<br/>datasource / datapool / mybatis"]
        CACHE["缓存与队列<br/>cache / redis / queue"]
        RT["实时通信<br/>socket* / sync / rpc"]
        AI["训练与观测<br/>ai-training / ueba<br/>datasearch / logger-*"]
        DEV["文件与远程能力<br/>control / cdp / filesystem / ssh"]
        OPS["采集与同步<br/>collect / sync / datalake"]
        TUN["隧道与云<br/>tunnel* / tencent / aliyun"]
        GOV["任务与治理<br/>job / taskdistribution / discovery<br/>configcenter / osgi / bundle / mcp"]
    end
    PARENT["spring-support-parent-starter（父 POM）<br/>统一依赖版本 / 插件 / 编译级别"]
    UTILS["utils-support-*<br/>底层工具：HTTP / JSON / SPI / 脚本迁移"]
    HOST --> STARTERS
    STARTERS --> PARENT
    PARENT --> UTILS
```

**构建口径（重要，依据根 `pom.xml`）**：

- 父 POM 的 `<modules>` 是实际构建模块的唯一清单（当前版本 `4.0.0.51`，`utils.version=4.0.0.51`）；
- `spring-support-bom` 在父 POM 中被注释，**暂不进 reactor**，因此依赖必须显式写版本号（见[四、快速上手](#四快速上手)）；
- `spring-api-support-*` 系列 artifact 由独立的 `spring-support-api-starter` 仓库构建，**不在本仓库 reactor 内**；如需本地联调，先在该仓库 `mvn install` 到本地仓库。
- 账号、服务器与完整 AI 业务分别使用 `spring-api-support-common-account-starter`、`spring-api-support-common-server-starter`、`spring-api-support-common-ai-starter`；服务器资产 MCP 适配已并入 common-server，通用 MCP 仍由本仓提供。监控、教育 AI、设备、通知与支付等业务归 API common；Docker 由用户指定迁回本仓 `spring-support-docker-starter`，其依赖 API common-server 属明确例外。

## 二、模块全景

按能力域归组，给出每组的代表入口 / Bean。常用模块的一句话定位与文档链接见[三、模块详解目录](#三模块详解目录)。

| 业务域 | 模块 | 代表入口 / Bean |
| --- | --- | --- |
| Web 公共 | common、oauth-client、swagger | `ApiProperties`、`AuthService`、`CaptchaProvider`、认证过滤器、Knife4j 页面、`ApiSwitchOverrideProvider` |
| 数据 | datasource、datapool、mybatis | `DataSource`、`JdbcTemplate`、`TransactionTemplate`、`MybatisPlusInterceptor`、`DatapoolProperties` |
| 缓存与队列 | cache、redis、queue | `CacheManager`、`CacheTemplate`、`RedissonClient`、`RedisTemplate`、`LockTemplate`、`MessageQueueTemplate`、`DeadLetterTemplate` |
| 实时通信 | socket、socket-websocket、socket-io、socket-sse、socket-rsocket、sync、rpc | `SocketSessionTemplate`、`SseTemplate`、`SyncServer`/`SyncClient`、`@RpcService`/`@RpcResource` |
| 任务与治理 | job、taskdistribution、collect、discovery、configcenter、osgi、bundle、mcp、support | `JobOperator`、`DataSyncServer`、`DiscoveryService`、`ConfigCenter`、`BundleManagerService`、`McpToolContributor`、`SupportObjectClient` |
| 训练与公共数据 | ai-training、ueba、datasearch | `TrainService`、`UebaEngine`、`CreditQueryProvider` |
| 可观测 | logger-arthas、logger-opentelemetry、logger-skywalking | `OtnlEngine`、`TraceContextProvider` |
| 文件与远程能力 | control、cdp、filesystem、ssh | `FileStorageTemplate`、`FileServerManager`、`SshServerService`、`WebRtcServer` |
| 隧道与云 | tunnel、tunnel-ngrok、tunnel-cloudflared、tunnel-tailscale、tencent、aliyun | `TunnelProvider`、`TencentWechatPayGateway`、`AliyunAlipayGateway`、`AlipayClient` |

## 三、模块详解目录

常用模块目录；完整构建清单以父 POM `<modules>` 为准，一句话定位取自各模块 README 开篇。

| 模块 | 一句话定位 | README |
| --- | --- | --- |
| spring-support-datasource-starter | 动态多数据源路由、`@DS` 切换、脚本初始化、SQL 监控、Calcite/Sharding/H2/SQLite | [README.md](spring-support-datasource-starter/README.md) |
| spring-support-common-starter | Web 公共底座：统一响应/加解密、灰度、功能开关、权限拦截、线程池、验证码、service-info | [README.md](spring-support-common-starter/README.md) |
| spring-support-collect-starter | 采集调度一体化平台：可视化流程编排 + 复用调度平台作业台账 | [README.md](spring-support-collect-starter/README.md) |
| spring-support-ai-starter | AI 能力底座：聚合 `ChatClient`、只读目录 `ChatClientCatalog`、`plugin.ai.chat.*` YAML 客户端（不含业务） | [README.md](spring-support-ai-starter/README.md) |
| spring-support-cache-starter | Caffeine + Redis 多级缓存：`@Cacheable` 增强、租户级缓存键、`CacheTemplate` | [README.md](spring-support-cache-starter/README.md) |
| spring-support-captcha-starter | 验证码能力：图形码签发（`/v1/captcha`）、登录验证统一入口、第三方人机验证与外部打码 | [README.md](spring-support-captcha-starter/README.md) |
| spring-support-mybatis-starter | MyBatis-Plus 增强：分页/乐观锁/逻辑删除、`@DataScope` 数据权限、慢 SQL、XML 热重载 | [README.md](spring-support-mybatis-starter/README.md) |
| spring-support-oauth-starter | 单点登录客户端：令牌校验、白名单、权限判定、登录页、会话控制 | [README.md](spring-support-oauth-starter/README.md) |
| spring-support-oauth-third-starter | 第三方登录：授权 URL、回调换票、账号绑定/解绑、待绑定身份、一次性换票 | [README.md](spring-support-oauth-third-starter/README.md) |
| spring-support-redis-starter | Redis 集成：Redisson、统一序列化模板、7 档 `CacheManager`、分布式锁、统一 KV 引擎 | [README.md](spring-support-redis-starter/README.md) |
| spring-support-filesystem-starter | 统一对象存储抽象（多 Provider）+ 内置 HTTP 文件服务器与任务化分片上传 | [README.md](spring-support-filesystem-starter/README.md) |
| spring-support-swagger-starter | springdoc + Knife4j 的 OpenAPI 3 文档聚合与启动期离线/在线导出；同时提供 v3 与 v1 兼容注解（`io.swagger.annotations`） | [README.md](spring-support-swagger-starter/README.md) |
| spring-support-dispatcher-starter | 消息分发：`MessageQueueTemplate`、`@QueueListener` 注解、DispatcherProvider 传输选择与死信门户 | [README.md](spring-support-dispatcher-starter/README.md) |
| spring-support-socket-starter | 前后端订阅发布：统一会话、协议 SPI、内置 NDJSON 与实例服务发现 | [README.md](spring-support-socket-starter/README.md) |
| spring-support-socket-websocket-starter | Spring 原生 WebSocket 实现：与应用同端口运行、P2P 房间信令 | [README.md](spring-support-socket-websocket-starter/README.md) |
| spring-support-socket-io-starter | Socket.IO 协议实现（netty-socketio）：独立端口、按 room 多实例，经 SPI 接入抽象层 | [README.md](spring-support-socket-io-starter/README.md) |
| spring-support-socket-rsocket-starter | `rsocket` 协议别名实现：用 WebSocket 文本通道承载 JSON 事件（非 RSocket 二进制协议） | [README.md](spring-support-socket-rsocket-starter/README.md) |
| spring-support-socket-sse-starter | SSE 服务端单向推送：`sse`/`sse-server` 双协议 + 独立事件总线（`SseTemplate`） | [README.md](spring-support-socket-sse-starter/README.md) |
| spring-support-rpc-starter | RPC 门面：`@RpcService`/`@RpcResource`，协议由 `plugin.rpc.type` 经 SPI 选择 | [README.md](spring-support-rpc-starter/README.md) |
| spring-support-sync-starter | 客户端/服务端双向同步通道：`SyncServer`/`SyncClient`，协议名经 `ServiceProvider` SPI 选择 | [README.md](spring-support-sync-starter/README.md) |
| spring-support-osgi-starter | Apache Felix OSGi 运行时：Gogo shell 远程管理、目录热部署、源码扩展点热重载、服务桥接 | [README.md](spring-support-osgi-starter/README.md) |
| spring-support-osgi-bundle-starter | OSGi Bundle 生命周期管理：按 Maven 坐标安装、原地升级、卸载与状态查询 | [README.md](spring-support-osgi-bundle-starter/README.md) |
| spring-support-discovery-starter | 服务发现：`ServiceDiscovery` SPI 多协议实现装配 + 统一查询门面 `DiscoveryService` | [README.md](spring-support-discovery-starter/README.md) |
| spring-support-docker-starter | Docker 管理：容器、镜像、网络、卷、镜像库与 SSE 执行回显；自带主机上下文契约与 Engine API 客户端，API 层以 provided 引用，本模块不依赖 API | [README.md](spring-support-docker-starter/README.md) |
| spring-support-configcenter-starter | 远程配置中心客户端（Nacos/Apollo/ZooKeeper/Redis）+ `@ConfigValue`/`@Value` 热更新 | [README.md](spring-support-configcenter-starter/README.md) |
| spring-support-datasearch-starter | 数据检索服务化：天气/定位/台风/汇率/节假日/IP 归属地的统一 `/v2/**` 契约 | [README.md](spring-support-datasearch-starter/README.md) |
| spring-support-tencent-starter | 腾讯（微信）能力：五种微信支付下单/查单/退款/通知验签 + 微信小程序登录 | [README.md](spring-support-tencent-starter/README.md) |
| spring-support-aliyun-starter | 支付宝开放平台集成：下单/查单/退款/单笔转账/通知验签 + 支付宝登录（仅支付宝） | [README.md](spring-support-aliyun-starter/README.md) |
| spring-support-ssh-starter | Apache SSHD 的 SSH 服务端：随应用启动可登录的 SSH/SFTP 服务端（缺省不监听，Bean 仍注册；显式 `enabled=true` 才起） | [README.md](spring-support-ssh-starter/README.md) |
| spring-support-job-starter | 自研分布式任务调度：`@Job` + `@Scheduled` 双扫描，SCHEDULER/EXECUTOR/SINGLE 三角色 | [README.md](spring-support-job-starter/README.md) |
| spring-support-tunnel-starter | 内网穿透统一入口：`TunnelProvider` SPI 折叠 ngrok/cloudflared/tailscale 差异 | [README.md](spring-support-tunnel-starter/README.md) |
| spring-support-tunnel-ngrok-starter | ngrok 官方 Agent SDK 实现：本机服务自动暴露公网 URL，无需独立 ngrok CLI | [README.md](spring-support-tunnel-ngrok-starter/README.md) |
| spring-support-tunnel-cloudflared-starter | Cloudflare Tunnel：管理外部 `cloudflared` 子进程，免账号 Quick Tunnel 开箱可用 | [README.md](spring-support-tunnel-cloudflared-starter/README.md) |
| spring-support-tunnel-tailscale-starter | Tailscale Funnel：基于 tailscale CLI 子进程把本机服务暴露为公网 HTTPS | [README.md](spring-support-tunnel-tailscale-starter/README.md) |
| spring-support-datapool-starter | 数据源中心：台账 CRUD、连通性探测、可复用 JDBC、Web 管理器、SSH 隧道与中间件管理面 | [README.md](spring-support-datapool-starter/README.md) |
| spring-support-control-starter | WebRTC 远程控制：信令服务 + 桌面采集 + 键鼠注入，`/control/**` 辅助接口 | [README.md](spring-support-control-starter/README.md) |
| spring-support-cdp-starter | CDP 调试模块：内嵌 headless Chromium，REST + WebSocket 透传 + 全局 SSE 事件流 | [README.md](spring-support-cdp-starter/README.md) |
| spring-support-ai-training-starter | AI 训练平台 REST 接入：ZIP 数据上传、异步训练调度、进度与超参数管理 | [README.md](spring-support-ai-training-starter/README.md) |
| spring-support-ueba-starter | UEBA 行为分析引擎装配：IP 异常流量检测 + 行为序列分析 + 风险融合 + 语义解释 | [README.md](spring-support-ueba-starter/README.md) |
| spring-support-asynctask-starter | 异步任务与任务分发：状态机 / 取消 / 进度 / 超时 / 重播 / 任务链 + 本机与远端派发、结果回传、节点保活与负载均衡 | [README.md](spring-support-asynctask-starter/README.md) |
| spring-support-logger-arthas-starter | Logger 的 Arthas 4 桥接：telnet 受限诊断出链路（`OtnlEngine` SPI `arthas`）并落 `LoggerEvent` | [README.md](spring-support-logger-arthas-starter/README.md) |
| spring-support-logger-opentelemetry-starter | Logger 链路桥接：OpenTelemetry/OTLP 客户端装配、HTTP 请求级 Span 埋点与本地查询 | [README.md](spring-support-logger-opentelemetry-starter/README.md) |
| spring-support-logger-skywalking-starter | Logger 链路桥接：`plugin.logger.skywalking.*` 写入 OAP 地址（引擎与上下文 SPI 由 utils 提供） | [README.md](spring-support-logger-skywalking-starter/README.md) |
| spring-support-apm-hotspot-starter | 自研 hotspot agent 扩展：进程内 Span 数据的 `ApmProvider`（SPI `hotspot`），无外部后端 | [README.md](spring-support-apm-hotspot-starter/README.md) |
| spring-support-support-starter | 认证对象分片分发装配：`plugin.support.*` Server/Client/Holder 自动配置，appkey 默认认证（可经契约换 OAuth） | [README.md](spring-support-support-starter/README.md) |

## 四、快速上手

### 4.1 加依赖与最小组合

没有启用 BOM 模块（父 POM 里 `spring-support-bom` 仍被注释），每个 starter 都要写版本号。一个典型 Web 服务通常这样开始：

```xml
<dependencies>
    <!-- Web 公共底座：统一响应/异常/参数校验/线程池/服务信息 -->
    <dependency>
        <groupId>com.chua</groupId>
        <artifactId>spring-support-common-starter</artifactId>
        <version>4.0.0.51</version>
    </dependency>
    <!-- 按需再加：数据源、缓存、任务、文件…… -->
</dependencies>
```

```yaml
plugin:
  api:
    uniform: true         # 统一响应（encode / decode 分开关见 plugin.api.encode.enable、plugin.api.decode.enable）
  job:
    enable: true
    role: SINGLE          # 单机；集群改成 SCHEDULER/EXECUTOR
```

启动类不需要任何 `@Enable*`，引依赖即生效（开关默认关的模块除外，见 5.4）。

### 4.2 按需组合，不要全量引入

桌面/服务端应用通常按需加 `filesystem-starter`、`datasource-starter` 等；服务器资产业务使用 API 仓的 `spring-api-support-common-server-starter`。**不要为了省事把全部 starter 一次引进来**——默认开关大多为关，但类路径上的自动配置仍会被加载和求值，排障成本会变高。

## 五、依赖与装配机制

### 5.1 自动装配发生在哪里

在构建模块的自动配置统一经 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册，具体条目以各模块实际文件为准；`socket-io`、`socket-rsocket` 的文件只保留说明，Bean 或注解分别由 `socket-starter` 门面与 swagger 提供方承担。例如：

```text
# spring-support-redis-starter
com.chua.starter.redis.support.RedisConfiguration
com.chua.starter.redis.support.CacheConfiguration
com.chua.starter.redis.support.LockTemplateConfiguration
```

### 5.2 例外生效方式

有两个模块不走标准 `imports` 路径，接入时必须知道：

| 模块 | 生效方式 |
| --- | --- |
| `spring-support-asynctask-starter` | 任务分发自动配置（`TaskDistributionAutoConfiguration`）已并入其标准 `imports`；旧模块的 `spring.factories` 随模块删除 |

### 5.3 spring.factories 扩展点

部分模块另有 `spring.factories`，它们用于 `EnvironmentPostProcessor`、`AdviceResolver`、`Protocol` 等扩展点（配置中心、数据源、Swagger、OAuth 的环境预处理都靠它，早于容器启动）；具体条目以当前模块资源为准。

### 5.4 开关：`enable` 与 `enabled` 并存

开关没有统一成一个拼写，这是现状，接入时以模块 README 里的“装配”一行为准。常用开关与默认值：

| 模块 | 开关 | 不配置时 |
| --- | --- | --- |
| redis | `plugin.redis.server.enable` | 开 |
| cache（Redis 二级） | `plugin.cache.enabled` | 开（`CacheProperties.enabled` 默认 true） |
| job | `plugin.job.enable` | 开 |
| queue | `plugin.queue.enable` | 开（死信 `plugin.queue.dead-letter.enable` 默认开，显式 `false` 才跳过；审计 `plugin.queue.audit.enabled` 默认关） |
| filesystem | `plugin.filesystem.enable` | 开（HTTP 文件服务器另有 `plugin.filesystem.storage-server.enable`） |
| socket | `plugin.socket.enable` | 开 |
| socket-websocket | `plugin.websocket.enable` | 开（P2P 房间配置前缀 `room.*`，需宿主自备 `RoomProperties` Bean） |
| ssh 服务端 | `plugin.ssh.server.enabled` | 装配开、**不监听**：`SshServerProperties.enabled` 默认 false，只注册 Bean；显式 true 才起 SSHD |
| bundle | `plugin.bundle.enabled` | 开 |
| config-center | `plugin.config-center.enable` | 开（未配置远端地址时无实际配置可拉） |
| oauth-client | `plugin.oauth.enable` | 开 |
| swagger | `plugin.swagger.enable` | 开 |
| tunnel | `plugin.tunnel.enable` | 开 |

> 表里「开/关」指 **Spring 自动装配**（`matchIfMissing`）与属性默认值，2026-12-16 按源码逐条核对；此前本表多处写成「关」是错的。装配开 ≠ 开箱可用：真正监听端口、连外部服务或出业务数据，还需要依赖与配置（见下文「依赖即带入」与各模块 README 的装配说明）。
| control | `control.webrtc.enabled` | 开 |
| cdp | `spring.cdp.enabled` | 开（会启动本机 Chromium） |

规律：

- 默认开：`matchIfMissing = true`（redis、job、oauth、swagger、tunnel、control 等）；
- 默认关：没写 `matchIfMissing`（queue、filesystem、socket、bundle、config-center 等），必须显式 `=true`；
- **条件通过 ≠ 功能启动**：`ssh`、`rpc` 等模块的配置类会在 `matchIfMissing=true` 时装配，但真正的监听/扫描还看字段本身（例如 `plugin.ssh.server.enabled` 默认 `false`，`SshServerService` 在 `afterPropertiesSet` 里才决定是否 `start()`）；
- `cdp` 的前缀是 `spring.cdp`，`control` 是 `control.webrtc`，不在 `plugin.*` 下；
- 同一模块可能有多个子开关（datasource 的 H2/SQLite/Calcite/Sharding、ai 的 generate/usage/protocol），总开关关掉后子开关不再求值。

### 5.5 条件装配与覆盖

模块大量使用 `@ConditionalOnMissingBean`。这意味着**你自己声明的同类型 Bean 会优先**，自动配置退避。三种关闭/替换方式，优先级从高到低：

1. **关开关**：`plugin.<域>.enable=false` / `enabled=false`，最干净；
2. **排除自动配置**：`spring.autoconfigure.exclude=com.chua.starter.xxx.XxxAutoConfiguration`，适合某个类反复抢 Bean；
3. **同名覆盖**：Boot 默认禁止 Bean 覆盖，必须同时设 `spring.main.allow-bean-definition-overriding=true`，只建议在迁移期临时使用。

`@ConditionalOnClass` 决定“类路径有才装配”：例如 `spring-support-cache-starter` 的 Redis 缓存配置要求 classpath 有 spring-data-redis。加依赖后没生效，先看这两类条件。

### 5.6 配置绑定规则

- **命名**：Java 字段 `openEmbedded` ↔ 配置 `open-embedded`（kebab-case），也接受 `openEmbedded`；YAML 推荐 kebab-case。
- **类型**：`Duration` 写 `30s`/`5m`；`DataSize` 写 `10MB`；枚举写大写常量（如 `plugin.job.role=SINGLE`）；`List<String>` 可用 YAML 列表或逗号分隔；`Map<String, XxxConfig>` 用 YAML 映射。
- **嵌套**：嵌套对象用点路径，如 `plugin.filesystem.storage-server.port`。
- **校验**：部分类带 `@Validated` / `@Min` / `@Max`；`ApiProperties`、`SocketProperties` 还带 `ignoreInvalidFields=true`，非法值会被忽略而不是启动失败。
- **未知字段**：默认忽略，不会报错；拼错前缀不会生效，也不会提示。

### 5.7 装配顺序

- 自动配置类之间用 `@AutoConfigureAfter`/`@AutoConfigureBefore` 与 `@AutoConfigureOrder` 定序（例如 SQL 监控排在最后、SQLite 引擎排在 H2 之后、SkyWalking 桥接排在 utils 的 SkyWalking 配置之后）。
- 数据源脚本用 `DataSourceScriptBeanPostProcessor`，保证建表脚本先于 `SqlSessionFactory`/`EntityManagerFactory` 执行。
- 配置中心、数据源、Swagger、OAuth 的环境变量在 `EnvironmentPostProcessor` 阶段就参与解析，早于 Bean 容器。

### 5.8 一条依赖的完整生效链路

```mermaid
flowchart LR
    A["pom.xml 引入 starter"] --> B["Spring Boot 启动"]
    B --> C{"装配来源"}
    C -->|"AutoConfiguration.imports"| D["候选自动配置类"]
    C -->|"spring.factories"| E["EnvironmentPostProcessor<br/>等扩展点，早于容器"]
    C -->|"META-INF/extensions SPI"| F["OtnlEngine / TraceContextProvider 等 SPI 实现"]
    D --> H{"@Conditional 条件评估<br/>OnProperty / OnClass / OnMissingBean"}
    E --> I["环境属性提前注入 Environment"]
    F --> H
    I --> H
    H -->|"开关开启 + 类路径满足<br/>且宿主无同类型 Bean"| J["Bean 注册进 Spring 容器"]
    H -->|"开关关闭 / 条件不满足"| K["跳过或退避"]
    J --> L["宿主 @Autowired / 构造器注入使用"]
    J --> M["/service-info 汇总各模块开关与端点"]
```

### 5.9 排查装配问题

1. 启动加 `--debug`，看 `ConditionEvaluationReport` 里哪个 `@ConditionalOnProperty`/`@ConditionalOnClass` 没通过；
2. 有 Actuator 时看 `/actuator/conditions` 与 `/actuator/configprops`；
3. `common-starter` 的 `/service-info` 会汇总各模块注册的开关与端点；
4. 确认生效方式：`imports`、`spring.factories`、SPI extensions，还是需要手动 `@Import`。

## 六、配置前缀索引

统计口径：根 POM `<modules>` 中实际在构建的模块；下表按模块归并 `@ConfigurationProperties` 前缀，用于反查，字段明细见各模块 README。

| 模块 | 配置前缀（`@ConfigurationProperties`） |
| --- | --- |
| common | `plugin.api`、`plugin.api.cors`、`plugin.api.security.header`、`plugin.actuator`、`plugin.captcha`、`plugin.captcha.external`、`plugin.ip`、`plugin.jackson`、`plugin.log`、`plugin.log.portal`、`plugin.message`、`plugin.nonce.sign`、`plugin.notice`、`plugin.optional`、`plugin.security.fingerprint`、`plugin.service-info`、`plugin.thread` |
| datasource | `plugin.datasource.calcite` / `.document` / `.materialized` / `.monitor` / `.script` / `.sharding`、`plugin.h2`、`plugin.sqlite`、`plugin.multi-datasource`（含 `.hikari`）、`plugin.transaction` |
| datapool | `plugin.datapool` |
| mybatis | `plugin.mybatis`、`plugin.mybatis.data.scope`、`plugin.mybatis.slow-sql` |
| cache | `plugin.cache` |
| redis | `plugin.redis.server` |
| job | `plugin.job` |
| queue | `plugin.queue`、`plugin.dead-letter` |
| sync | `plugin.sync`、`plugin.sync.datasync` |
| taskdistribution | `plugin.taskdistribution` |
| socket | `plugin.socket` |
| socket-websocket | `plugin.websocket`、`room` |
| rpc | `plugin.rpc` |
| ssh | `plugin.ssh.server` |
| filesystem | `plugin.filesystem`、`plugin.filesystem.storage-server`、`plugin.filesystem.upload` |
| control | `control.webrtc` |
| ai-training | `plugin.ai.training` |
| ueba、logger-opentelemetry、logger-skywalking | `plugin.ueba`、`plugin.logger.opentelemetry`、`plugin.logger.skywalking` |
| discovery、configcenter、osgi、bundle、collect、sync | `plugin.discovery`、`plugin.config-center`、`plugin.osgi`、`plugin.bundle`、`plugin.collect`、`plugin.sync`、`plugin.sync.datasync` |
| oauth-client、swagger、tunnel、tunnel-ngrok、tunnel-cloudflared、tunnel-tailscale、cdp、tencent、aliyun | `plugin.oauth`、`plugin.swagger`、`plugin.swagger.export`、`plugin.tunnel`、`plugin.ngrok`、`plugin.cloudflared`、`plugin.tailscale`、`spring.cdp`、`plugin.tencent.mini-app` / `.open-platform` / `.wechat-pay`、`plugin.aliyun.alipay` |

## 七、常见问题

**Q1：依赖加了，但容器里没有对应的 Bean。** 按顺序查：开关是否显式打开（5.4 默认值表）；类路径条件是否满足（`@ConditionalOnClass`）；是否已有同类型 Bean 导致退避（`@ConditionalOnMissingBean`）；模块是否不走 `imports`（见 5.2）。加 `--debug` 看具体失败条件。

**Q2：两个 starter 都注册 `MybatisPlusInterceptor`，会不会冲突？** 会。`mybatis-starter`、`device-starter` 都提供分页拦截器，后者用 `@ConditionalOnMissingBean` 退避；宿主自己再声明仍可能重复分页。统一只保留一个，其余兜底 Bean 自动让位。

**Q3：配置写了却不生效。** 先确认前缀拼写（`enable` 还是 `enabled`）与 kebab-case；`List`/`Map`/`Duration` 写法见 5.6。属性类带 `ignoreInvalidFields=true` 时类型错误被静默忽略，不报错，最容易误判。

**Q4：启动报 `BeanDefinitionOverrideException`。** 说明声明了和 starter 同名的 Bean。优先删掉同名 Bean 改同类型覆盖；确需同名，再临时开 `spring.main.allow-bean-definition-overriding=true`。

**Q5：端口冲突。** 常见默认端口：`control-starter` WebRTC 信令 10000、`ssh-starter` 2222、`redis-starter` 嵌入式 6379、`filesystem-starter` standalone 文件服务端口。同机多实例逐个改独立端口或关掉对应模块。

**Q6：生产环境建议关掉什么。** `cdp-starter`、`swagger-starter` 的导出/调试页、`filesystem` 的 `dir-list`。这些默认值不一定是关的（见 5.4），要显式配置。

**Q7：Boot 3 升 Boot 4 要注意什么。** 父 POM 已是 Boot 4.1.2，包名仍是 `jakarta.*`；`@AutoConfiguration` 与 `imports` 机制不变。主要核对三方依赖版本与 `spring.factories` 扩展点，按模块 README 的「与其它 starter 的关系」逐项核对。

## 八、版本与兼容性

| 项 | 口径 |
| --- | --- |
| 项目版本 | `4.0.0.51` |
| 父 POM | `spring-boot-starter-parent:4.1.2`（`spring.boot.version=4.1.2`） |
| Java | 25（编译级别与 GraalVM 运行时均按 JDK 25） |
| 命名空间 | `jakarta.*` |
| BOM | `spring-support-bom` 被注释、暂不发布，依赖需显式写版本号 |
| utils 底座 | `utils-support-*` 随 `utils.version=4.0.0.51` 对齐 |
| 跨仓库 artifact | `spring-api-support-*` 由 `spring-support-api-starter` 仓库构建，联调前先 `mvn install` |

- 从 Boot 3 升级到 Boot 4：`@AutoConfiguration`、`AutoConfiguration.imports` 机制不变，主要核对三方依赖与 `spring.factories` 扩展点（见 Q7）。
- GraalVM Native Image 支持见[附录 B](#附录-bgraalvm-native-image-支持)。

## 九、使用场景

按典型形态给出最小模块组合（依赖写法见[四、快速上手](#四快速上手)）；更细的组合与排他关系见各模块 README 的「与其它 starter 的关系」。

- **标准 Web 后端**：common + datasource + mybatis + redis + cache + job + swagger + oauth-client——统一响应/异常/线程池 + 数据访问 + 缓存 + 调度 + 文档 + 认证；
- **公共业务装配**：账号、通知、AI、设备与监控按 [API 仓库](../spring-support-api-starter/README.md) 的 common-* 模块组合，向下复用本仓的持久化、缓存与 Socket 能力；
- **文件与对象存储**：filesystem（需要公网回调时加 tunnel-*）——多 Provider 存储 + 内嵌文件服务器；
- **数据集成 / 同步**：datasync + datasource + queue——目录/数据库映射同步，队列做削峰与失败重放；
- **链路追踪 / 日志收敛**：logger-opentelemetry（OTLP 装配 + 请求级 Span）或 logger-skywalking（OAP 查询）；APM 模块已整体移除；
- **内网穿透发布**：tunnel + tunnel-ngrok / tunnel-cloudflared / tunnel-tailscale——统一入口按 Provider 切换隧道实现；
- **插件化扩展**：osgi + bundle（按 Maven 坐标装卸 Bundle）；
- **浏览器自动化 / 远程控制**：cdp（`spring.cdp.enabled=true` 启动本机 Chromium）、control（WebRTC 信令 + 桌面采集，注意 10000 端口）。

## 十、扩展点

仓库的扩展点分五类，按介入时机从早到晚排列：

1. **`spring.factories` 环境扩展**（5 个模块：`spring-support-datasource-starter`、`spring-support-common-starter`、`spring-support-oauth-starter`、`spring-support-swagger-starter`、`spring-support-configcenter-starter`）——注册 `EnvironmentPostProcessor`、`AdviceResolver`、`Protocol` 等扩展点，早于容器启动，见 5.3。
2. **自动装配清单**（`AutoConfiguration.imports`）——50 个模块携带、48 个登记 115 条自动配置类（`socket-io`、`socket-rsocket` 的文件只保留说明，不登记类）；宿主可用 `spring.autoconfigure.exclude` 整类排除（见 5.5）。
3. **`META-INF/extensions` SPI**——部分能力的扩展实现走该通道（见 5.2）。
4. **业务 SPI 接口**——面向新增实现方，注册后由门面 / 注册表统一调度：`ChatClient`（模型对话客户端 SPI，实现在 account 侧注册、ai 只消费；免登录渠道实现为 `FreeChannelChatClient`）、`DeviceProvider`（device 厂商接入）、`OtnlEngine`（链路查询后端：opentelemetry、skywalking）、`TunnelProvider`（tunnel 隧道实现：ngrok、cloudflared、tailscale）、`CaptchaProvider`（common 验证码）。
5. **Bean 覆盖与开关**——`@ConditionalOnMissingBean` 让宿主同类型 Bean 优先；关开关、排除自动配置、同名覆盖三种手段见 5.5。socket 门面另按 `plugin.socket.protocol` 在 SSE / Socket.IO / RSocket 实现间切换。

> 写自定义扩展时优先复用底层 `utils-support-*` 已有能力（HTTP / JSON / SPI / 脚本迁移）；同一能力出现两份实现视为缺陷。

## 附录 A：文件在线预览能力矩阵

预览链路分两段：**取字节**（文件服务 `/fs` 接口，`raw=true` 直出对象字节）和**渲染**（前端 `@file-viewer` 按扩展名选渲染器）；客户端渲染失败才退服务端通道（`?format=pdf` 转换或 `render=server` HTML 页）。WPS 家族文件没有同名渲染器，预览前按**容器魔数**改名到真实家族（只改交给渲染器的那份 `File`，下载名仍是原后缀）：`.wps`/`.wpt` → `.docx`/`.doc`，`.et`/`.ett` → `.xlsx`/`.xls`，`.dps`/`.dpt` → `.pptx`/`.ppt`。

实测结论（真实样本）：`.wps`/`.wpt`（OOXML 容器）正文直渲通过；`.et` 表格、单元格、选区统计通过；`.docx`/`.xlsx`/`.pdf` 历史回归通过；`.arrow`/`.feather` 表头、列类型、分页通过；`.jsonl`/`.ndjson` 文本面板直渲通过。两个易误判现场：① 本机 Office/WPS 另存的文件可能被防泄密软件**透明加密**，预览会明确提示；② 服务端兜底的 PDF 转换器取决于部署环境，没有时只能退 iframe + 「下载原文件」。

## 附录 B：GraalVM Native Image 支持

本项目（Spring Boot 4.1.2）已为 GraalVM Native Image 提供基础支持，模块级 `META-INF/native-image` 反射与资源元数据覆盖 `spring-support-common-starter`、`spring-support-filesystem-starter`、`spring-support-rpc-starter`、`spring-support-socket-io-starter`、`spring-support-sync-starter`；AI 元数据随业务迁入 API 的 `spring-api-support-common-ai-starter`。在**应用模块**（含 `@SpringBootApplication` 入口类）中执行：

```bash
mvn -Pnative native:compile
# Windows 需 GraalVM for JDK 25 + Visual Studio 构建工具链，确保 native-image 可用并设置 GRAALVM_HOME
# 使用 FFM（java.lang.foreign）或 JNI 加载动态库时，追加原生访问权限：
#   -Dnative.buildtools.build-args="--enable-native-access=ALL-UNNAMED,--enable-url-protocols=http,https"
```

在 GraalVM JDK（如 Corretto 25 / GraalVM for JDK 25）上运行时，本项目可直接使用，无需修改。

## 附录 C：全模块能力矩阵（2026-12-14）

矩阵按代码扫描填充（`@ConditionalOnProperty`、`@RequestMapping`、`META-INF/extensions` 索引）：开关列为条件装配处数，SPI 列为索引/注解数。**表中计数是 2026-12-14 的扫描快照**（之后代码仍在演进，例如 2026-12-16 复核发现多处开关默认值已改为「缺省开」），判断当前装配行为请以各模块 `README.md` 的「能力矩阵 / 配置开关」与 `docs/MODULE.md` §2/§3 为准，不要拿本表数字当现状。逐模块明细见同两处文档。

| 模块 | 一句话定位 | 开关 | SPI | 文档 |
| --- | --- | --- | --- | --- |
| spring-support-datasource-starter | 动态多数据源路由、`@DS` 切换、分组负载、脚本初始化、SQL 监控、Calcite/Sharding | 8 处 | 1 索引 | [README](spring-support-datasource-starter/README.md) · [MODULE.md](spring-support-datasource-starter/docs/MODULE.md) |
| spring-support-common-starter | Web 公共底座：统一响应/加解密、CORS、防重放、嗅探、灰度、功能开关、权限拦截、验证码 | 17 处 | 6 索引 | [README](spring-support-common-starter/README.md) · [MODULE.md](spring-support-common-starter/docs/MODULE.md) |
| spring-support-mail-starter | SMTP 发送实现（`spring.mail.*` 直连真实发送器） | — | — | [README](spring-support-mail-starter/README.md) · [MODULE.md](spring-support-mail-starter/docs/MODULE.md) |
| spring-support-email-starter | 邮件域完整能力：IMAP/POP3、附件/内联图、草稿/移动/标星、临时邮箱 | — | 1 索引 | [README](spring-support-email-starter/README.md) · [MODULE.md](spring-support-email-starter/docs/MODULE.md) |
| spring-support-oauth-third-starter | 第三方登录（SSO）：回调编排、绑定/解绑、一次性换票、待绑定身份 | — | — | [README](spring-support-oauth-third-starter/README.md) · [MODULE.md](spring-support-oauth-third-starter/docs/MODULE.md) |
| spring-support-collect-starter | 采集调度一体化：可视化流程编排 + 作业台账 + 排期/告警 | 10 处 | 1 注解 | [README](spring-support-collect-starter/README.md) · [MODULE.md](spring-support-collect-starter/docs/MODULE.md) |
| spring-support-cache-starter | Caffeine 多级缓存、`@Cacheable` 增强、租户级键、`CacheTemplate` | 1 处 | — | [README](spring-support-cache-starter/README.md) · [MODULE.md](spring-support-cache-starter/docs/MODULE.md) |
| spring-support-ai-starter | 对话客户端聚合、只读目录、YAML 客户端 | 2 处 | — | [README](spring-support-ai-starter/README.md) · [MODULE.md](spring-support-ai-starter/docs/MODULE.md) |
| spring-support-captcha-starter | 图形码签发、登录验证、第三方人机验证、外部打码 | 5 处 | 5 `@Spi` | [README](spring-support-captcha-starter/README.md) · [MODULE.md](spring-support-captcha-starter/docs/MODULE.md) |
| spring-support-mybatis-starter | MyBatis-Plus 增强：分页/乐观锁/逻辑删除、`@DataScope`、慢 SQL、XML 热重载 | 2 处 | 1 注解 | [README](spring-support-mybatis-starter/README.md) · [MODULE.md](spring-support-mybatis-starter/docs/MODULE.md) |
| spring-support-tshark-starter | 网络抓包业务：会话捕获、SQLite 报文存储与检索 | — | — | [README](spring-support-tshark-starter/README.md) · [MODULE.md](spring-support-tshark-starter/docs/MODULE.md) |
| spring-support-oauth-starter | 单点登录客户端：令牌校验、白名单、权限判定、登录页、会话控制、AK/SK 与 AppKey | 4 处 | 3 注解 | [README](spring-support-oauth-starter/README.md) · [MODULE.md](spring-support-oauth-starter/docs/MODULE.md) |
| spring-support-redis-starter | Redis 集成：Redisson、统一模板、7 档 TTL 缓存、分布式锁、KV 引擎 | 2 处 | 1 索引 | [README](spring-support-redis-starter/README.md) · [MODULE.md](spring-support-redis-starter/docs/MODULE.md) |
| spring-support-filesystem-starter | 统一对象存储抽象 + 内置 HTTP 文件服务器（路径穿透防护）+ 分片上传 | 2 处 | 4 索引 | [README](spring-support-filesystem-starter/README.md) · [MODULE.md](spring-support-filesystem-starter/docs/MODULE.md) |
| spring-support-swagger-starter | springdoc + Knife4j 文档聚合与导出；v3/v1 注解收敛提供方 | 2 处 | — | [README](spring-support-swagger-starter/README.md) · [MODULE.md](spring-support-swagger-starter/docs/MODULE.md) |
| spring-support-dispatcher-starter | 消息分发：`MessageQueueTemplate`、死信门户、SPI 传输选择 | 3 处 | — | [README](spring-support-dispatcher-starter/README.md) · [MODULE.md](spring-support-dispatcher-starter/docs/MODULE.md) |
| spring-support-socket-starter | 前后端订阅发布：统一会话、协议 SPI、实例发现 | 1 处 | 1 索引 | [README](spring-support-socket-starter/README.md) · [MODULE.md](spring-support-socket-starter/docs/MODULE.md) |
| spring-support-socket-websocket-starter | Spring 原生 WebSocket（同端口） | 1 处 | — | [README](spring-support-socket-websocket-starter/README.md) · [MODULE.md](spring-support-socket-websocket-starter/docs/MODULE.md) |
| spring-support-socket-io-starter | Socket.IO 协议实现（独立端口） | — | 1 索引 | [README](spring-support-socket-io-starter/README.md) · [MODULE.md](spring-support-socket-io-starter/docs/MODULE.md) |
| spring-support-socket-rsocket-starter | RSocket 别名实现（WebSocket 文本通道 JSON 事件） | — | 1 索引 | [README](spring-support-socket-rsocket-starter/README.md) · [MODULE.md](spring-support-socket-rsocket-starter/docs/MODULE.md) |
| spring-support-socket-sse-starter | SSE 服务端单向推送 + 独立事件总线 | 1 处 | 1 索引 | [README](spring-support-socket-sse-starter/README.md) · [MODULE.md](spring-support-socket-sse-starter/docs/MODULE.md) |
| spring-support-rpc-starter | RPC 门面：`@RpcService`/`@RpcResource`，协议经 SPI 选择 | 1 处 | 2 索引 | [README](spring-support-rpc-starter/README.md) · [MODULE.md](spring-support-rpc-starter/docs/MODULE.md) |
| spring-support-sync-starter | 客户端/服务端双向同步通道，协议经 SPI 选择 | 2 处 | 2 索引 | [README](spring-support-sync-starter/README.md) · [MODULE.md](spring-support-sync-starter/docs/MODULE.md) |
| spring-support-osgi-starter | Apache Felix OSGi 运行时：Gogo shell、目录热部署、服务桥接 | 5 处 | — | [README](spring-support-osgi-starter/README.md) · [MODULE.md](spring-support-osgi-starter/docs/MODULE.md) |
| spring-support-osgi-bundle-starter | Bundle 生命周期：按 Maven 坐标安装/升级/卸载/查询 | 1 处 | — | [README](spring-support-osgi-bundle-starter/README.md) · [MODULE.md](spring-support-osgi-bundle-starter/docs/MODULE.md) |
| spring-support-datalake-starter | 数据湖：管线编排、采集器、订阅与指标/SSE | 2 处 | — | [README](spring-support-datalake-starter/README.md) · [MODULE.md](spring-support-datalake-starter/docs/MODULE.md) |
| spring-support-travel-starter | 时间回溯：DataSource→TimeRawEngine、清理编排与 `/v2/travel/**`、`/v2/delta-history/**` 兼容读 | — | 4 索引 | [README](spring-support-travel-starter/README.md) · [MODULE.md](spring-support-travel-starter/docs/MODULE.md) |
| spring-support-discovery-starter | 服务发现 SPI 多协议装配 + 统一 `DiscoveryService` 门面 | — | — | [README](spring-support-discovery-starter/README.md) · [MODULE.md](spring-support-discovery-starter/docs/MODULE.md) |
| spring-support-docker-starter | Docker 管理：容器/镜像/网络/卷/模板/SSE 回显，主机令牌契约 | — | — | [README](spring-support-docker-starter/README.md) · [MODULE.md](spring-support-docker-starter/docs/MODULE.md) |
| spring-support-scatter-starter | Scatter 集群组网：自研 gossip 服务发现与转发 | 3 处 | — | [README](spring-support-scatter-starter/README.md) · [MODULE.md](spring-support-scatter-starter/docs/MODULE.md) |
| spring-support-configcenter-starter | 远程配置中心客户端（Nacos/Apollo/ZK/Redis）+ 热更新 | 1 处 | — | [README](spring-support-configcenter-starter/README.md) · [MODULE.md](spring-support-configcenter-starter/docs/MODULE.md) |
| spring-support-datasearch-starter | 公共数据服务：天气/定位/台风/汇率/节假日/IP 归属地 | 1 处 | 40 注解 | [README](spring-support-datasearch-starter/README.md) · [MODULE.md](spring-support-datasearch-starter/docs/MODULE.md) |
| spring-support-logger-starter | 日志采集/检索：服务端存储、查询、链路汇聚与诊断端点 | 4 处 | 1 索引 | [README](spring-support-logger-starter/README.md) · [MODULE.md](spring-support-logger-starter/docs/MODULE.md) |
| spring-support-logger-arthas-starter | Logger 的 Arthas 4 桥接：受限 telnet 诊断转 `OtnlEngine`（SPI `arthas`）并落 `LoggerEvent` | 1 处 | 1 索引 | [README](spring-support-logger-arthas-starter/README.md) · [MODULE.md](spring-support-logger-arthas-starter/docs/MODULE.md) |
| spring-support-tencent-starter | 腾讯微信：五种支付下单/查单/退款/通知验签 + 小程序登录 | 1 处 | 1 索引 | [README](spring-support-tencent-starter/README.md) · [MODULE.md](spring-support-tencent-starter/docs/MODULE.md) |
| spring-support-aliyun-starter | 支付宝开放平台：下单/查单/退款/转账/通知验签 + 登录 | 1 处 | 1 索引 | [README](spring-support-aliyun-starter/README.md) · [MODULE.md](spring-support-aliyun-starter/docs/MODULE.md) |
| spring-support-ssh-starter | Apache SSHD 服务端：SSH/SFTP 登录服务（缺省不监听，Bean 仍注册） | 1 处 | — | [README](spring-support-ssh-starter/README.md) · [MODULE.md](spring-support-ssh-starter/docs/MODULE.md) |
| spring-support-job-starter | 分布式任务调度：`@Job` + `@Scheduled`，三角色选主 | 4 处 | 6 索引 | [README](spring-support-job-starter/README.md) · [MODULE.md](spring-support-job-starter/docs/MODULE.md) |
| spring-support-asynctask-starter | 异步任务与任务分发：状态机/取消/进度/超时/重播 + 远端派发 | 5 处 | — | [README](spring-support-asynctask-starter/README.md) · [MODULE.md](spring-support-asynctask-starter/docs/MODULE.md) |
| spring-support-tunnel-starter | 内网穿透统一入口：`TunnelProvider` SPI | 1 处 | — | [README](spring-support-tunnel-starter/README.md) · [MODULE.md](spring-support-tunnel-starter/docs/MODULE.md) |
| spring-support-tunnel-ngrok-starter | ngrok 官方 Agent SDK 实现 | 1 处 | — | [README](spring-support-tunnel-ngrok-starter/README.md) · [MODULE.md](spring-support-tunnel-ngrok-starter/docs/MODULE.md) |
| spring-support-tunnel-cloudflared-starter | Cloudflare Tunnel（cloudflared 子进程） | 1 处 | — | [README](spring-support-tunnel-cloudflared-starter/README.md) · [MODULE.md](spring-support-tunnel-cloudflared-starter/docs/MODULE.md) |
| spring-support-tunnel-tailscale-starter | Tailscale Funnel（tailscale CLI 子进程） | 1 处 | — | [README](spring-support-tunnel-tailscale-starter/README.md) · [MODULE.md](spring-support-tunnel-tailscale-starter/docs/MODULE.md) |
| spring-support-datapool-starter | 数据源中心：台账 CRUD、连通探测、Web 管理器、备份与同步 | — | 3 索引 | [README](spring-support-datapool-starter/README.md) · [MODULE.md](spring-support-datapool-starter/docs/MODULE.md) |
| spring-support-mcp-starter | MCP 服务端通用传输：streamable-HTTP 端点与工具契约 | 1 处 | — | [README](spring-support-mcp-starter/README.md) · [MODULE.md](spring-support-mcp-starter/docs/MODULE.md) |
| spring-support-support-starter | 认证对象分片分发装配：Server/Client/Holder + appkey 默认认证 | 3 处 | — | [README](spring-support-support-starter/README.md) · [MODULE.md](spring-support-support-starter/docs/MODULE.md) |
| spring-support-control-starter | WebRTC 远程控制：信令、桌面采集、键鼠注入 | — | — | [README](spring-support-control-starter/README.md) · [MODULE.md](spring-support-control-starter/docs/MODULE.md) |
| spring-support-cdp-starter | CDP 调试：内嵌 headless Chromium，REST + WS + SSE 事件流 | — | — | [README](spring-support-cdp-starter/README.md) · [MODULE.md](spring-support-cdp-starter/docs/MODULE.md) |
| spring-support-ai-training-starter | AI 训练平台 REST 接入：数据上传、异步调度、进度与超参数 | 1 处 | — | [README](spring-support-ai-training-starter/README.md) · [MODULE.md](spring-support-ai-training-starter/docs/MODULE.md) |
| spring-support-ueba-starter | UEBA 行为分析：异常流量检测、行为序列、风险融合 | 1 处 | — | [README](spring-support-ueba-starter/README.md) · [MODULE.md](spring-support-ueba-starter/docs/MODULE.md) |
| spring-support-logger-opentelemetry-starter | Logger 链路桥接：OTel 客户端装配 + 请求级 Span | 2 处 | — | [README](spring-support-logger-opentelemetry-starter/README.md) · [MODULE.md](spring-support-logger-opentelemetry-starter/docs/MODULE.md) |
| spring-support-logger-skywalking-starter | Logger 链路桥接：SkyWalking OAP 地址绑定 | 1 处 | — | [README](spring-support-logger-skywalking-starter/README.md) · [MODULE.md](spring-support-logger-skywalking-starter/docs/MODULE.md) |

### 安全类能力速查（对应常见提问）

| 提问 | 结论 | 落点 |
| --- | --- | --- |
| CORS | 支持 | `spring-support-common-starter`：`plugin.api.cors.enable`（默认开）、`allowed-origins` 默认空=不放行任何跨域来源；filesystem 文件服务器另有 `allowed-origins`（默认 `*`） |
| 限流 | 支持 | `spring-support-datasource-starter`：`ConcurrentEndpoint` 管理端点 + `RateLimiterFlow`（utils 编排）+ `ConcurrentRateLimiterConfig` 落库；dispatcher 另有消息限流 |
| 黑白名单 | 支持 | common-starter：`plugin.api.internal.global-allowed-ips/services` 内部白名单、`plugin.api.gray.*-white-list` 灰度白名单、加解密 `white-list` 不加密路径 |
| 路径穿透 | 支持 | `spring-support-filesystem-starter`：请求路径与文件动作参数统一筛查 `..`、反斜杠、NUL 与双重编码，命中 400 |
| 防重放 | 支持 | common-starter：`NonceUtils`（`x-nonce` 一次性 + 时间戳窗口 + 签名，已用 nonce 缓存拒绝）；嗅探挑战 nonce 同为一次性 |
| 请求/响应加密 | 支持（默认关） | common-starter：`plugin.api.decode.enable`（请求解密）、`plugin.api.encode.enable`（响应加密），算法 `aes/keylog`，含白名单与 keylog 文件 |
| once 判断（幂等） | 支持 | common-starter：`IdempotentTemplate`（acquire/release/complete）；请求级 once 由 Nonce 一次性复用承担 |
| 机器人嗅探 | 支持 | common-starter：`BotSniffFilter`（`plugin.security.sniff.enabled` 默认开），两段式挑战/拒绝，判定引擎在 utils `BotSniffGuard` |
| SSO | 支持 | `spring-support-oauth-starter`（令牌校验/白名单/权限/登录页，address 支持 `discovery://`）+ `spring-support-oauth-third-starter`（GitHub/Gitee/Google/OIDC/微信回调、绑定解绑、一次性换票） |

