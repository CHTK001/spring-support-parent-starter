# spring-support-logger-arthas-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.logger.arthas`（LoggerArthasProperties，spring-support-logger-arthas-starter/src/main/java/com/chua/starter/logger/arthas/LoggerArthasProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `attachOnStartup` | `boolean` | `false` |
| `telnetPort` | `int` | `3658` |
| `host` | `String` | `"127.0.0.1"` |
| `serviceName` | `String` | — |
| `timeoutMs` | `long` | `20_000L` |
| `maxSamples` | `int` | `3` |
| `timeoutSeconds` | `int` | `10` |
| `maxOutputChars` | `int` | `48 * 1024` |
| `maxTraces` | `int` | `200` |
| `deniedClassPrefixes` | `List<String>` | `new ArrayList<>(List.of("java.", "javax.", "jdk.", "sun.", "com.sun."))` |

```yaml
plugin.logger.arthas:
  enabled: true
  attachOnStartup: false
  telnetPort: 3658
  host: "127.0.0.1"
  serviceName: <<值>>
  timeoutMs: 20_000L
  maxSamples: 3
  timeoutSeconds: 10
  maxOutputChars: 48 * 1024
  maxTraces: 200
  deniedClassPrefixes: new ArrayList<>(List.of("java.", "javax.", "jdk.", "sun.", "com.sun."))
```
