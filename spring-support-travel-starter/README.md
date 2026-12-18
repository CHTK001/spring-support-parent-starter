# spring-support-travel-starter

时间回溯 Spring 装配：DataSource → `TimeRawEngine`（JDBC），清理编排 `CleanFlow`，`/v2/travel/**` 回溯端点。

## 启用与配置

依赖即开启（`plugin.travel.enabled` 缺省 `true`），只需保证宿主有唯一 `DataSource` 与对应 JDBC 引擎模块（h2/mysql/postgresql…）。

```yaml
plugin:
  travel:
    engine: jdbc            # jdbc（默认）/ memory / file，或任意已装配的 SPI 名
    shard-key: DAY          # DAY / MONTH / HOUR / NUMBER
    shard-size: 100000      # 仅 NUMBER 分片使用
    file-dir: ${user.home}/travel-events   # engine=file 时的落盘目录
    url: redis://127.0.0.1:6379            # engine=redis 等需连接实现时注入
    access-token: ""         # 写端点令牌；空=只放行回环/私网
    allow-private-network: true            # 未配令牌时是否放行私网来源
    clean:
      retention-days: 30    # 与备份保留策略同口径
      max-count: 100000
      limit: 1000           # 单次清理上限
      triggers: scheduled   # 可多个：scheduled,query,timewheel,threshold,on-write,manual
      interval-ms: 3600000
```

## 端点（`/v2/travel`）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/overview` | 引擎、最大位点、分片粒度与清单、总量 |
| GET | `/changes` | 分页回溯（kind/sourceId/database/table/op/pkHash/traceId/field/keyword/seq 窗/三时间窗/分页） |
| GET | `/records/{seq}` | 按位点取单条（不存在 404） |
| GET | `/rows/{database}/{table}/{pkHash}` | 行版本链（按 seq 升序） |
| GET | `/shards` | 物理分片盘点 |
| GET | `/stats?days=30` | 近 N 天每日聚合（总量 / 新增 / 修改 / 删除 / 事件）与合计；超上限标记 `truncated` |
| GET | `/plan` | 清理预览（只读） |
| POST | `/clean?provider=` | 执行清理（空=全部） |
| GET | `/captures` | 可用捕获实现（cdc / jdbc-diff）及运行状态 |
| GET | `/captures/status` | 运行中实例的位点与启动时刻 |
| POST | `/captures/{name}/start` | 启动捕获（body：jdbcUrl/username/password/tables/ttlMillis/options） |
| POST | `/captures/{name}/stop` | 停止捕获（幂等） |

时间参数一律毫秒时间戳；`ingestFrom/ingestTo` 是默认回溯轴（落库时间），`eventFrom/eventTo` 为源端时间，`saveFrom/saveTo` 为业务写入时间。

## 前端

查看页在 `@pages/datalake` 的 `/datalake/travel`（`TravelView.vue`），复用数据湖菜单分组；页面只读为主，回滚仅预览。

## 能力边界

- 写端点（`POST /clean`、`/captures/**`）有准入闸门：`plugin.travel.access-token` 非空时须带 `X-Travel-Token` 或 `Authorization: Bearer`；为空时只放行回环与私网（`allow-private-network=false` 则仅回环）。**用户级角色鉴权与审计未实现**，仍由宿主网关负责。
- 捕获实现（`cdc` / `jdbc-diff`）随 `utils-support-travel-starter` 同 jar 提供，宿主引入 travel-starter 即具备；未装配时启动请求明确报「未找到捕获实现」。
- `/v2/delta-history/**` 兼容端点读 travel 的 `datalake-event`；配置版本端点没有对应数据，未提供。
- SQL 只有 `travel_seq`；事件分片表 `travel_event_yyyyMMdd` 由引擎首次写入时自动创建。
