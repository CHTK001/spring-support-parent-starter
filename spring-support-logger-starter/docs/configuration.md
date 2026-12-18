# spring-support-logger-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.log`（LogProperties，spring-support-logger-starter/src/main/java/com/chua/starter/common/support/log/LogProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `true` |
| `openInterfaceLog` | `boolean` | `false` |
| `slowRequestThresholdMs` | `long` | `3000` |

```yaml
plugin.log:
  enable: true
  openInterfaceLog: false
  slowRequestThresholdMs: 3000
```

## `plugin.log.portal`（TracePortalProperties，spring-support-logger-starter/src/main/java/com/chua/starter/common/support/log/TracePortalProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `false` |
| `file` | `String` | `"./logs/trace-portal.log"` |
| `maxEventsPerTrace` | `int` | `200` |
| `idleMillis` | `long` | `3000L` |
| `maxPendingTraces` | `int` | `512` |
| `sweepIntervalMillis` | `long` | `1000L` |

```yaml
plugin.log.portal:
  enabled: false
  file: "./logs/trace-portal.log"
  maxEventsPerTrace: 200
  idleMillis: 3000L
  maxPendingTraces: 512
  sweepIntervalMillis: 1000L
```

## `plugin.service-info`（ServiceInfoProperties，spring-support-logger-starter/src/main/java/com/chua/starter/common/support/serviceinfo/ServiceInfoProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `true` |
| `banner` | `boolean` | `true` |
| `authEnable` | `boolean` | `false` |
| `infrastructure` | `boolean` | `true` |
| `authUsername` | `String` | `"admin"` |
| `authPassword` | `String` | `""` |
| `authIpWhitelist` | `Set<String>` | `new LinkedHashSet<>()` |

```yaml
plugin.service-info:
  enable: true
  banner: true
  authEnable: false
  infrastructure: true
  authUsername: "admin"
  authPassword: ""
  authIpWhitelist: new LinkedHashSet<>()
```

## `plugin.logger`（LoggerProperties，spring-support-logger-starter/src/main/java/com/chua/starter/logger/properties/LoggerProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `type` | `String` | `"client"` |
| `appName` | `String` | `""` |
| `transport` | `String` | `"tcp"` |
| `frameworks` | `String` | `"auto"` |
| `serviceName` | `String` | `"logger-server"` |
| `scatterId` | `String` | `""` |
| `serverUrl` | `String` | `""` |
| `batchSize` | `int` | `100` |
| `flushIntervalMs` | `long` | `1000L` |
| `queueCapacity` | `int` | `8192` |
| `host` | `String` | `"0.0.0.0"` |
| `port` | `int` | `19391` |
| `serviceName` | `String` | `"logger-server"` |
| `scatterId` | `String` | `""` |
| `ingestToken` | `String` | `""` |
| `traceRequestsPerMinute` | `int` | `60` |
| `ingestRequestsPerMinute` | `int` | `300` |
| `engine` | `String` | `"datasource-bean"` |
| `retentionHours` | `long` | `72L` |
| `memoryCapacity` | `int` | `100000` |

```yaml
plugin.logger:
  type: "client"
  appName: ""
  transport: "tcp"
  frameworks: "auto"
  serviceName: "logger-server"
  scatterId: ""
  serverUrl: ""
  batchSize: 100
  flushIntervalMs: 1000L
  queueCapacity: 8192
  host: "0.0.0.0"
  port: 19391
```
