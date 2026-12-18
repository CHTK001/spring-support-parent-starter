# spring-support-asynctask-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.taskdistribution`（TaskDistributionProperties，spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/properties/TaskDistributionProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `nodeId` | `String` | — |
| `strategy` | `DispatchStrategy` | `DispatchStrategy.ROUND` |
| `enabled` | `boolean` | `true` |
| `batchSize` | `int` | `1` |
| `consumerThreads` | `int` | `1` |
| `storeType` | `String` | `"memory"` |
| `storePath` | `String` | `"./data/taskstore/"` |
| `sourceUrl` | `String` | — |
| `journalStoreType` | `String` | — |
| `journalPath` | `String` | — |
| `writeBackIntervalMs` | `long` | `2000L` |
| `writeBackBaseBackoffMs` | `long` | `5000L` |
| `writeBackMaxBackoffMs` | `long` | `300000L` |
| `token` | `String` | — |
| `connectTimeoutMs` | `long` | `5000L` |
| `nodes` | `List<NodeConfig>` | `new ArrayList<>()` |
| `scatterEnabled` | `boolean` | `true` |
| `scatterServicePath` | `String` | — |
| `scatterRefreshMillis` | `long` | `5000L` |
| `server` | `ServerConfig` | `new ServerConfig()` |
| `task` | `TaskConfig` | `new TaskConfig()` |
| `nodeId` | `String` | — |
| `host` | `String` | — |
| `port` | `int` | — |
| `tags` | `Map<String, String>` | `new LinkedHashMap<>()` |
| `weight` | `int` | `1` |
| `enabled` | `boolean` | `true` |
| `port` | `int` | `19390` |
| `host` | `String` | `"0.0.0.0"` |
| `protocol` | `String` | `"tcp"` |
| `timeoutMs` | `long` | `30000` |
| `maxRetries` | `int` | `3` |

```yaml
plugin.taskdistribution:
  nodeId: <<值>>
  strategy: DispatchStrategy.ROUND
  enabled: true
  batchSize: 1
  consumerThreads: 1
  storeType: "memory"
  storePath: "./data/taskstore/"
  sourceUrl: <<值>>
  journalStoreType: <<值>>
  journalPath: <<值>>
  writeBackIntervalMs: 2000L
  writeBackBaseBackoffMs: 5000L
```
