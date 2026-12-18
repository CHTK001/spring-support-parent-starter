# spring-support-logger-skywalking-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.logger.skywalking`（LoggerSkywalkingProperties，spring-support-logger-skywalking-starter/src/main/java/com/chua/starter/logger/skywalking/LoggerSkywalkingProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `url` | `String` | `"http://127.0.0.1:12800"` |
| `username` | `String` | — |
| `password` | `String` | — |
| `timeout` | `long` | `5000L` |

```yaml
plugin.logger.skywalking:
  url: "http://127.0.0.1:12800"
  username: <<值>>
  password: <<值>>
  timeout: 5000L
```
