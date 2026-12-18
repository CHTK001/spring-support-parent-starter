# spring-support-tunnel-tailscale-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.tailscale`（TailscaleProperties，spring-support-tunnel-tailscale-starter/src/main/java/com/chua/starter/tailscale/support/TailscaleProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `true` |
| `binary` | `String` | — |
| `authKey` | `String` | — |
| `startTimeout` | `Duration` | `Duration.ofSeconds(60)` |
| `failFast` | `boolean` | `false` |
| `autoStart` | `boolean` | `true` |
| `autoStartStored` | `boolean` | `true` |
| `storeDir` | `String` | — |

```yaml
plugin.tailscale:
  enable: true
  binary: <<值>>
  authKey: <<值>>
  startTimeout: Duration.ofSeconds(60)
  failFast: false
  autoStart: true
  autoStartStored: true
  storeDir: <<值>>
```
