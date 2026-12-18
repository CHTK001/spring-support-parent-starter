# spring-support-datalake-starter

数据中台 Starter：按 `datalake.enabled=true` 构建、启动并随容器关闭停止 `DatalakeServer`，暴露 `/v2/datalake/**` 管理端点（管线 CRUD / 运行统计 / 订阅器 / Sink 清单），并提供管线配置的 JDBC 落库（`JdbcPipelineManager` → `sys_datalake_pipeline`），使管线配置在服务重启后仍然存在。

- 坐标：`com.chua:spring-support-datalake-starter:4.0.0.51`
- 基线：Spring Boot 4（父 pom `spring-support-parent-starter` 统一管理），pom 无打包插件配置（纯库 jar）
- 边界：本模块负责服务端生命周期装配与**管理面**（配置 CRUD + 只读统计）。数据面（管线执行、数据分发、Sink 投递、订阅推送）全部在 `utils-support-datalake-*` 三个底层包（core / sink / subscribe）中；本模块**不包含** cdc / mqtt / webhook / query 等扩展通道
- 依赖方向：宿主应用 → 本 starter → `utils-support-datalake-starter` + `utils-support-datalake-sink-starter` + `utils-support-datalake-subscribe-starter` + `spring-boot-autoconfigure` + `spring-web`

## 1. 架构图

```mermaid
graph TB
    subgraph HOST["宿主 Spring Boot 应用"]
        CFG["datalake.enabled=true"]
        DS["DataSource<br/>（唯一候选）"]
        AC["DatalakeManageAutoConfiguration<br/>本模块自动装配"]
        CTRL["DatalakeManageController<br/>/v2/datalake/**"]
        JDBC["JdbcPipelineManager<br/>管线配置落库"]
        TABLE[("sys_datalake_pipeline<br/>id / dsl / gmt_create / gmt_modified")]
    end

    subgraph CORE["utils 数据中台核心"]
        SERVER["DatalakeServer<br/>管线引擎 + SinkManager + SubscriberManager"]
    end

    CFG -->|"开启服务端与管理端点"| AC
    AC -->|"DatalakeServerBuilder.build() / start() / stop()"| SERVER
    DS -->|"@ConditionalOnSingleCandidate"| JDBC
    AC -->|"@Bean jdbcPipelineManager"| JDBC
    AC -->|"@Bean datalakeManageController<br/>@ConditionalOnProperty datalake.enabled=true"| CTRL
    CTRL -->|"getPipelineManager()"| JDBC
    CTRL -->|"getSinkManager() / getSubscriberManager()"| SERVER
    JDBC -->|"写穿持久化"| TABLE
```

| 层 | 类 | 职责 |
|:---|:---|:---|
| 装配层 | `com.chua.starter.datalake.configuration.DatalakeManageAutoConfiguration` | 条件装配 `JdbcPipelineManager`、`DatalakeServer` 与 `DatalakeManageController`；不依赖 API configuration |
| 端点层 | `com.chua.starter.datalake.controller.DatalakeManageController` | `/v2/datalake/**` 管理端点（管线 CRUD、统计、订阅器、Sink） |
| 持久层（底层） | `com.chua.datalake.support.pipeline.JdbcPipelineManager` | 在内存编译缓存之上「写穿数据库」，落库表 `sys_datalake_pipeline` |
| 服务端（底层） | `com.chua.datalake.support.server.DatalakeServer` | 数据中台控制中心，由本模块构建、启动与停止；宿主可提供同型 Bean 接管 |

## 2. 能力概览与端点一览

本模块对外只有一个 REST 入口前缀 `/v2/datalake`，全部端点如下（均要求 `datalake.enabled=true`，否则整个前缀 404）：

| 方法 | 路径 | 能力 | 成功返回 |
|:-----|:-----|:-----|:---------|
| GET | `/v2/datalake/pipelines` | 管线清单：id、DSL 原文、审计时间、运行计数（按 id 升序） | `[{id, dsl, gmtCreate, gmtModified, count}]` |
| GET | `/v2/datalake/pipelines/{id}` | 单条管线详情（DSL 原文 + 运行计数）；不存在时报 400 | `{id, dsl, count}` |
| POST | `/v2/datalake/pipelines` | 新建或更新管线：先校验 DSL 可解析，再写穿数据库并刷新引擎编译缓存 | `{id}` |
| DELETE | `/v2/datalake/pipelines/{id}` | 删除管线（同步清库与编译缓存）；不存在时报 400 | `{id, deleted: true}` |
| GET | `/v2/datalake/stats` | 运行统计：总吞吐、管线/订阅器/Sink 数量与单管线计数 | `{total, pipelines, subscribers, sinks, perPipeline: [{id, count}]}` |
| GET | `/v2/datalake/subscribers` | 已登记订阅器清单 | `[{subscriberId, topics}]` |
| GET | `/v2/datalake/sinks` | 已注册 Sink 清单（类型 + 是否带数据源） | `[{type, hasDataSource}]` |

参数/状态类错误（`IllegalArgumentException` / `IllegalStateException`）统一映射为 **400**，返回体为 `{"error": "<原因>"}`，例如 `{"error":"管线不存在: xxx"}`、`{"error":"管线 DSL 解析失败: ..."}`。

自动装配 Bean 的条件：

| Bean | 类型 | 装配条件 | 缺条件时的行为 |
|:-----|:-----|:---------|:---------------|
| `jdbcPipelineManager` | `PipelineManager`（实际 `JdbcPipelineManager`） | 宿主存在**唯一候选** `DataSource`（`@ConditionalOnSingleCandidate`）且未自定义 `PipelineManager`（`@ConditionalOnMissingBean`） | 不装配；本模块的 `DatalakeServerBuilder` 回退默认内存实现 `DefaultPipelineManager`（重启后管线配置丢失） |
| `datalakeServer` | `DatalakeServer` | `datalake.enabled=true` 且宿主未提供同型 Bean | 不构建、不启动；宿主自定义 Bean 时沿用宿主实例 |
| `datalakeManageController` | `DatalakeManageController` | `datalake.enabled=true`（`@ConditionalOnProperty`，缺省不装配） | 端点整体 404，前端呈现「数据中台未启用」空态 |

> 控制器沿用属性条件，避免跨自动装配类按 BeanDefinition 登记先后判定造成端点被跳过；服务端与管理端点现在统一由本模块装配。数据源自动配置先于本配置，唯一候选 `DataSource` 存在时可装配 JDBC 管线管理器。

## 3. 引入方式

Maven：

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-datalake-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

接入条件：

1. **数据中台核心在类路径**：本 starter 已传递引入 `utils-support-datalake-*` 三个包，无需额外声明；
2. **开启数据中台**：配置 `datalake.enabled=true`，本 starter 自动装配服务端与管理端点；不需要引入 API 公共配置模块；
3. **持久化按需配置**：宿主存在唯一 `DataSource` 候选时，本 starter 自动装配 `JdbcPipelineManager` 完成配置落库；没有数据源仍可使用纯内存模式。

## 4. 配置说明

本模块自身**只读取一个配置项**，且没有 `*Properties` 配置类；其余行为均由 Bean 条件与底层 datalake 核心决定。

### 4.1 配置总表

| 配置键 | 含义 | 默认值 | 影响范围 |
|:-------|:-----|:-------|:---------|
| `datalake.enabled` | 是否启用数据中台。`true` 时本 starter 装配并启动 `DatalakeServer`，同时暴露 `/v2/datalake/**` 管理端点 | `false`（不启用） | `DatalakeServer` 生命周期 + 本模块全部管理端点 |

> 数据面 / 管线执行 / Sink / 订阅器的更细粒度参数属于 `utils-support-datalake-*` 底层核心，不在本模块配置范围内，此处不展开。

### 4.2 逐项配置示例

**`datalake.enabled`** —— 数据中台总开关。

- 含义：控制 `DatalakeServer` 是否随应用启动，以及本模块管理端点是否装配。
- 默认值：`false`。不配置或配为 `false` 时，`DatalakeServer` 不启动、`/v2/datalake/**` 整体 404。
- YAML 示例：

```yaml
datalake:
  enabled: true   # 开启数据中台与管理端点；缺省/false 时管理端点整体 404
```

**宿主数据源（落库前提，非本模块配置项）** —— `JdbcPipelineManager` 需要一个唯一候选 `DataSource` 才会装配；配置方式与宿主其它模块共用同一套 Spring 数据源配置：

```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/monitordb
    username: your-username
    password: your-password
```

## 5. 使用示例

### 5.1 完整 application.yml

```yaml
server:
  port: 8080

spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/monitordb
    username: your-username
    password: your-password

datalake:
  enabled: true   # 启用数据中台 + /v2/datalake 管理端点
```

启动后，本 starter 自动完成：

1. `JdbcPipelineManager` 装配：建表 `sys_datalake_pipeline`（`CREATE TABLE IF NOT EXISTS`，MySQL/H2 兼容）并全表预载进内存编译缓存；
2. `DatalakeServer` 启动：拉起管线引擎、Sink、订阅器；容器关闭时调用 `stop()`；
3. `/v2/datalake/**` 管理端点上线（鉴权沿用宿主统一接口鉴权体系，不设免鉴权白名单）。

落库表结构（由 `JdbcPipelineManager` 启动时自动创建，无需手工执行 DDL）：

```sql
CREATE TABLE IF NOT EXISTS sys_datalake_pipeline (
    id VARCHAR(128) PRIMARY KEY,
    dsl TEXT,
    gmt_create DATETIME,
    gmt_modified DATETIME
);
```

### 5.2 管线 CRUD（curl）

管线 DSL 的结构对应底层 `PipelineConfig`：`id` + `stages`（stage 名 → filter / parser / cleaner / standardizer / sink 动作列表）。`POST /pipelines` 的请求体为 `{"id": "...", "dsl": "<JSON 字符串>"}`，`dsl` 是管线配置的 JSON 文本，保存前会先校验可解析。

```bash
BASE=http://localhost:8080

# 1) 保存（新建或更新）一条管线：json 解析 + 空值过滤，结果下沉 jdbc 与 realtime
curl -X POST "$BASE/v2/datalake/pipelines" \
  -H 'Content-Type: application/json' \
  -d '{
    "id": "pipeline-001",
    "dsl": "{\"id\":\"pipeline-001\",\"stages\":{\"default\":{\"filter\":[{\"name\":\"null-filter\"}],\"parser\":[{\"name\":\"json\"}],\"sink\":[{\"type\":\"jdbc\"},{\"type\":\"realtime\"}]}}}"
  }'
# => {"id":"pipeline-001"}

# 2) 管线清单（含 DSL 原文与运行计数）
curl "$BASE/v2/datalake/pipelines"

# 3) 单条管线详情
curl "$BASE/v2/datalake/pipelines/pipeline-001"

# 4) 删除管线
curl -X DELETE "$BASE/v2/datalake/pipelines/pipeline-001"
# => {"id":"pipeline-001","deleted":true}

# 5) 运行统计
curl "$BASE/v2/datalake/stats"

# 6) 订阅器与 Sink 清单
curl "$BASE/v2/datalake/subscribers"
curl "$BASE/v2/datalake/sinks"
```

### 5.3 典型消费方式

管理面前端（数据中台控制台）启动时先 `GET /v2/datalake/stats` 与 `GET /v2/datalake/pipelines` 渲染总览；未启用（404）时呈现「数据中台未启用」空态。数据接入方（CDC / MQTT / Webhook 等采集通道）属于底层 datalake 扩展模块，不经过本管理面。

## 6. 注意事项

1. **默认不启用**：`datalake.enabled` 缺省为 `false`，此时 `DatalakeServer` 不启动、`/v2/datalake/**` 整体 404。这是设计内行为（前端据此显示未启用空态），不是故障。
2. **落库失败自动降级**：`JdbcPipelineManager` 构造时建表/预载失败（如数据库不可达）**不会**阻断应用启动，而是降级为纯内存模式并记录 error——重启后管线配置将丢失。生产环境请确保数据源可用。
3. **单数据源候选要求**：`jdbcPipelineManager` 带 `@ConditionalOnSingleCandidate(DataSource.class)`；宿主存在多个 `DataSource` 且未标记主候选时，落库管理器不会装配（管线退化为内存模式）。此时可自行声明 `PipelineManager` Bean 接管。
4. **自定义 PipelineManager 必须是 `DefaultPipelineManager`**：管理端点内部把 `DatalakeServer.getPipelineManager()` 强转为 `DefaultPipelineManager`；注入了其它实现时端点统一返回 400 `{"error":"管线管理器不可用"}`。
5. **DSL 先校验后落库**：保存前会用 `PipelineConfig` 解析校验，坏 DSL 返回 400，不会写穿进库导致引擎侧静默告警。
6. **统计计数是内存态**：`/stats` 与管线 `count` 来自 `StatisticSink` 的内存计数器，应用重启后归零；它只做吞吐观测，不承载业务数据。
7. **Sink 由 SPI 在服务端构建期注册**：`DatalakeServerBuilder` 构建时通过 SPI 扫描注册全部 `DataSink`（如 `statistic`、`jdbc`、`realtime` 等，以各 Sink `type()` 为准）；构建后晚注册的 Sink 要到管线下次执行才生效。
8. **本模块不开设任何监听端口**：构建 `DatalakeServer` 时未注入 API 服务端；管理端点挂载在宿主应用的 Web 容器上。
9. **鉴权**：`/v2/datalake/**` 沿用宿主统一接口鉴权体系，本模块不设免鉴权白名单。
10. **扩展通道不随本模块带入**：cdc / mqtt / webhook / query 等数据接入通道是独立的底层扩展包，本 starter 刻意不依赖；需要时另行引入对应模块。
11. **AI 处理段要宿主给 `ChatClient`**：`filter-ai` / `parser-ai` / `cleaner-ai` / `standardizer-ai` 由 utils 的 `AiStageClients` 静态绑定客户端，本模块的 `AiStageChatClientBinder`（同样受 `datalake.enabled=true` 门控）在启动时按「`ChatClient` Bean → `ChatClientCatalog#getDefault()`」绑定、关闭时解绑。两者都没有时不启动失败：`GET /v2/datalake/stages` 里这些段返回 `available=false`，管线引用时 fail-closed 丢弃并写 trace。装 `spring-api-support-common-ai-starter` 的宿主由 `ChatClientRegistry` 提供目录即可直接可用；**不要改成按 SPI 名去取**——`ChatClient` 的实现构造器都要 `ChatClientSetting`（渠道凭据），无参 `getExtension` 取不到。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty，8 Bean 复用） | 支持 | `datalake.enabled`（`DatalakeManageAutoConfiguration` 八 Bean 级，`havingValue="true"` 无 matchIfMissing，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/datalake,/stream |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `datalake.enabled` | `@ConditionalOnProperty(name="datalake.enabled", havingValue="true")`（无 `plugin.` 前缀、无 matchIfMissing，八 Bean 共用） | 关闭（不装配管理端点与服务端原材料；注意与全仓 `plugin.*` 前缀约定不同，勿写成 `plugin.datalake.enabled`） |

