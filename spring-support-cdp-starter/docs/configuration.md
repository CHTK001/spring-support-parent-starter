# spring-support-cdp-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `spring.cdp`（CdpProperties，spring-support-cdp-starter/src/main/java/com/chua/starter/cdp/config/CdpProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `port` | `int` | `9222` |
| `executable` | `String` | — |
| `headless` | `boolean` | `true` |
| `userDataDir` | `String` | — |
| `proxy` | `String` | — |
| `userAgent` | `String` | — |
| `viewportWidth` | `int` | `1280` |
| `viewportHeight` | `int` | `900` |
| `launchTimeout` | `Duration` | `Duration.ofSeconds(120)` |
| `commandTimeout` | `Duration` | `Duration.ofSeconds(30)` |
| `screenshotTimeout` | `Duration` | `Duration.ofSeconds(60)` |
| `args` | `List<String>` | `new ArrayList<>()` |
| `wsPath` | `String` | `"/ws/cdp"` |
| `enableConsole` | `boolean` | `true` |
| `enableNetwork` | `boolean` | `true` |
| `enabled` | `boolean` | `true` |
| `port` | `int` | `9223` |
| `host` | `String` | `"0.0.0.0"` |
| `externalUrl` | `String` | — |
| `sessionTtl` | `Duration` | `Duration.ofMinutes(30)` |
| `maxSessions` | `int` | `8` |
| `allowedHosts` | `List<String>` | `new ArrayList<>()` |
| `injectScript` | `boolean` | `true` |

```yaml
spring.cdp:
  enabled: true
  port: 9222
  executable: <<值>>
  headless: true
  userDataDir: <<值>>
  proxy: <<值>>
  userAgent: <<值>>
  viewportWidth: 1280
  viewportHeight: 900
  launchTimeout: Duration.ofSeconds(120)
  commandTimeout: Duration.ofSeconds(30)
  screenshotTimeout: Duration.ofSeconds(60)
```
