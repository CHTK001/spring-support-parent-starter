# spring-support-datalake-deltalake-starter

Delta Lake 表格式读写与历史查询（`/v2/delta-history/**`）：把 utils 层 `DeltaHistoryStore`/`JdbcDeltaHistoryStore` 装配成 Spring Bean，并把存储接线到数据湖服务端已注册的 `HistorySink`。本模块本身不开新端口、不另建表结构之外的业务，只做装配与时间旅行/版本读端点。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-datalake-deltalake-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

## 1. 架构与边界

- **上游**：`utils-support-datalake-deltalake-starter`（门户与 JDBC 存储）、`utils-support-datalake-starter`（`DatalakeServer`/`SinkManager`）、`utils-support-datalake-sink-starter`（`HistorySink` 契约）、宿主 `DataSource`。
- **装配入口**：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `DeltaLakeHistoryAutoConfiguration`（`@AutoConfiguration`，排在数据源自动配置与 `DatalakeManageAutoConfiguration` 之后）。
- **与数据湖主模块同开关**：历史存储、Sink 接线、控制器三 Bean 同受 `datalake.enabled=true` 门控（无 `plugin.` 前缀、无 matchIfMissing）。未开启或宿主无单数据源时整体不装配，前端据 404 呈现未启用空态，不返回假数据。
- **本模块不负责**：数据湖管线/采集器/订阅器主端点（归 `spring-support-datalake-starter`）、Delta 表 DDL 的业务语义（归 utils 存储实现）、前端页面。

```mermaid
flowchart LR
    ds["宿主 DataSource"] --> cfg["DeltaLakeHistoryAutoConfiguration"]
    cfg --> store["DeltaHistoryStore<br/>JdbcDeltaHistoryStore"]
    cfg --> wiring["DeltaHistorySinkWiring<br/>注入已注册 HistorySink"]
    store --> ctrl["DeltaHistoryController<br/>/v2/delta-history/**"]
    srv["DatalakeServer（数据湖主模块）"] --> wiring
```

## 2. 装配条件与 Bean

类级无总门控；三个 Bean 各自带条件，缺一则无对应能力：

| Bean | 条件 | 说明 |
|---|---|---|
| `deltaHistoryStore` | `datalake.enabled=true` + 唯一 `DataSource` 候选 + `@ConditionalOnMissingBean(DeltaHistoryStore)` | 以宿主数据源构建 `JdbcDeltaHistoryStore`；读分片配置后回填 |
| `deltaHistorySinkWiring` | `datalake.enabled=true` | Bean 创建时扫描服务端已注册 Sink，给每个 `HistorySink` 注入存储（占用位标记类，无独立业务） |
| `deltaHistoryController` | `datalake.enabled=true` + `@ConditionalOnMissingBean(DeltaHistoryController)` | 时间旅行/版本端点控制器 |

分片配置直接读环境属性（非独立配置类）：`datalake.history.shard-key`（缺省 `DAY`）、`datalake.history.number-shard-size`（缺省 `100000`，数值分片每片上限）。

## 3. HTTP 端点

类级路径 `/v2/delta-history`（`DeltaHistoryController`，`@RestController`，直接返回 `Map/List`，无 `ReturnResult` 信封）：

| 端点 | 说明 |
|---|---|
| `GET /overview` | 总览：`maxSeq`、`shardKey`、`shardTables`、`total` |
| `GET /as-of-seq/{seq}/page?pageNum=1&pageSize=20` | 按位点时间旅行分页（`seq <= asOf`，升序） |
| `GET /as-of-time/page?asOf=...&pageNum=1&pageSize=20` | 按时刻时间旅行分页（受理时刻 ≤ asOf，内部 +1 纳秒闭合） |
| `GET /range?from&to&seqFrom&seqTo` | 区间全量读：时间窗 `[from,to)` 与位点窗 `[seqFrom,seqTo)` 取交集 |
| `GET /range-page?...` | 区间分页读：与 `/range` 同窗，返回 `rows/total/pageNum/pageSize/totalPages/hasNext` |
| `GET /export?mode=range\|seq\|time&...` | CSV 导出（带 UTF-8 BOM，附件名 `delta-history.csv`）；`seq` 按位点闭区间、`time` 按时刻闭区间，其余按区间；整段读，大区间先用窗口收窄 |
| `GET /shards` | 分片盘点：每张物理分片表的行数与受理时刻跨度（只读，不建表删表） |
| `POST /config/{bizKey}/version` | 保存一条配置版本（追加不覆盖）：体含 `content`、`operator`，返回新版本号 |
| `GET /config/{bizKey}/versions` | 某业务键的全部配置版本（升序） |

时间参数用 ISO `LocalDateTime`（`@DateTimeFormat(iso=DATE_TIME)`）。事件行字段：`seq/traceId/pipelineId/serviceId/source/topics/eventTime/ingestTime/payload/raw`。

## 4. 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| `datalake.enabled` | `@ConditionalOnProperty(name="datalake.enabled", havingValue="true")`（三 Bean 级，无前缀、无 matchIfMissing；与数据湖主模块同键，排障 404 先核两模块是否同开） | 关闭（历史端点整体不装配） |
| `datalake.history.shard-key` | 环境属性直读（`DeltaLakeHistoryAutoConfiguration#deltaHistoryStore`），非门控，仅决定分片粒度 | `DAY` |
| `datalake.history.number-shard-size` | 环境属性直读（数值分片每片上限） | `100000` |

宿主有多个 `DataSource` 候选时 `deltaHistoryStore` 不装配（`@ConditionalOnSingleCandidate`），需宿主收敛为单数据源或自提供 `DeltaHistoryStore` Bean。

## 5. 使用示例

```yaml
# 与数据湖主模块同一个开关：开启后本模块三 Bean 一并装配
datalake:
  enabled: true
  history:
    shard-key: DAY            # 可选：DAY / NUMBER 等（见 utils ShardKey）
    number-shard-size: 100000 # 可选：数值分片每片上限
```

```bash
curl 'http://localhost:8080/v2/delta-history/overview'
curl 'http://localhost:8080/v2/delta-history/range-page?pageNum=1&pageSize=20'
curl 'http://localhost:8080/v2/delta-history/export?mode=seq&seqTo=1000' -o delta-history.csv
```

## 6. 能力矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| 配置开关（共 1 处 ConditionalOnProperty，3 Bean 复用） | 支持 | `datalake.enabled` 三 Bean 级（`DeltaLakeHistoryAutoConfiguration` L52/L75/L109） |
| HTTP 端点 | 支持 | `/v2/delta-history` 全集（`DeltaHistoryController` 映射，含 `/range-page`、`/export`、`/shards`、配置版本两端点） |
| 历史分页/导出/分片统计 | 支持 | `DeltaHistoryController#rangePage/exportCsv/shards`；utils `DeltaHistoryStoreTest` 与 `/range-page`、`/shards`、`/export` 真实回读（见 `docs/MODULE.md` §2） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 `@Spi` 注解（见 §3）；消费面是 utils 门户类型（`DeltaHistoryStore`/`HistorySink`），非本模块索引 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| `datalake.enabled` | `@ConditionalOnProperty(name="datalake.enabled", havingValue="true")`（三 Bean 级，无 `plugin.` 前缀、无 matchIfMissing） | 关闭（不装配历史存储、Sink 接线与端点） |

## HTTP 端点

| 控制器 | 路径 |
|---|---|
| DeltaHistoryController | /v2/delta-history |

## SPI

| SPI 接口 | 别名 | 实现类 | 状态 |
| --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | 未实测 |

模块级上下文见 [docs/MODULE.md](docs/MODULE.md)。
