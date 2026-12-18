# spring-support-logger-opentelemetry-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.logger.opentelemetry`（LoggerOpenTelemetryProperties，spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `serviceName` | `String` | `"unknown-service"` |
| `sampler` | `String` | `"always_on"` |
| `ratio` | `double` | `1.0` |
| `endpoint` | `String` | — |
| `publicKey` | `String` | — |
| `secretKey` | `String` | — |
| `compression` | `String` | — |
| `timeoutMs` | `long` | `OtlpSetting.DEFAULT_TIMEOUT` |
| `connector` | `String` | `"http"` |
| `instrumentHttp` | `boolean` | `true` |
| `ignorePaths` | `List<String>` | `new ArrayList<>(List.of("/actuator"))` |

```yaml
plugin.logger.opentelemetry:
  enabled: true
  serviceName: "unknown-service"
  sampler: "always_on"
  ratio: 1.0
  endpoint: <<值>>
  publicKey: <<值>>
  secretKey: <<值>>
  compression: <<值>>
  timeoutMs: OtlpSetting.DEFAULT_TIMEOUT
  connector: "http"
  instrumentHttp: true
  ignorePaths: new ArrayList<>(List.of("/actuator"))
```
