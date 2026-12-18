# spring-support-tunnel-cloudflared-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.cloudflared`（CloudflaredProperties，spring-support-tunnel-cloudflared-starter/src/main/java/com/chua/starter/cloudflared/support/CloudflaredProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `true` |
| `binary` | `String` | — |
| `token` | `String` | — |
| `hostname` | `String` | — |
| `localUrl` | `String` | — |
| `noAutoUpdate` | `boolean` | `true` |
| `logLevel` | `String` | `"info"` |
| `startTimeout` | `Duration` | `Duration.ofSeconds(40)` |
| `failFast` | `boolean` | `false` |
| `autoStart` | `boolean` | `true` |
| `autoStartStored` | `boolean` | `true` |
| `storeDir` | `String` | — |

```yaml
plugin.cloudflared:
  enable: true
  binary: <<值>>
  token: <<值>>
  hostname: <<值>>
  localUrl: <<值>>
  noAutoUpdate: true
  logLevel: "info"
  startTimeout: Duration.ofSeconds(40)
  failFast: false
  autoStart: true
  autoStartStored: true
  storeDir: <<值>>
```
