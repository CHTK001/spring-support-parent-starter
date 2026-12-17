# spring-support-travel-starter

时间回溯 Spring 装配：DataSource → `TimeRawEngine`（JDBC），清理编排 `CleanFlow`，`/v2/travel/**` 回溯端点。

## 启用与配置

依赖即开启（`plugin.travel.enabled` 缺省 `true`），只需保证宿主有唯一 `DataSource` 与对应 JDBC 引擎模块（h2/mysql/postgresql…）。

```yaml
plugin:
  travel:
    shard-key: DAY          # DAY / MONTH / HOUR / NUMBER
    shard-size: 100000      # 仅 NUMBER 分片使用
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
| GET | `/plan` | 清理预览（只读） |
| POST | `/clean?provider=` | 执行清理（空=全部） |

时间参数一律毫秒时间戳；`ingestFrom/ingestTo` 是默认回溯轴（落库时间），`eventFrom/eventTo` 为源端时间，`saveFrom/saveTo` 为业务写入时间。

## 能力边界

- 端点默认只读；**清理执行端点当前未加权限注解**，部署前必须由网关或后续补 `@Permission(admin)`。
- `/v2/delta-history/**` 兼容端点尚未迁入本模块，前端历史页在迁移完成前仍依赖旧模块。
- SQL 只有 `travel_seq`；事件分片表 `travel_event_yyyyMMdd` 由引擎首次写入时自动创建。
