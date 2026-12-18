# spring-support-tunnel-ngrok-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.ngrok`（NgrokProperties，spring-support-tunnel-ngrok-starter/src/main/java/com/chua/starter/ngrok/support/NgrokProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | `true` |
| `authtoken` | `String` | — |
| `metadata` | `String` | — |
| `serverAddr` | `String` | — |
| `caCert` | `String` | — |
| `heartbeatInterval` | `Duration` | — |
| `heartbeatTolerance` | `Duration` | — |
| `type` | `String` | `"http"` |
| `mode` | `String` | `"forward"` |
| `domain` | `String` | — |
| `subdomain` | `String` | — |
| `remoteAddress` | `String` | — |
| `scheme` | `String` | `"HTTPS"` |
| `compression` | `boolean` | `false` |
| `basicAuth` | `String` | — |
| `basicAuthUsername` | `String` | — |
| `basicAuthPassword` | `String` | — |
| `failFast` | `boolean` | `false` |
| `extraLocalPorts` | `String` | — |
| `autoStart` | `boolean` | `true` |
| `autoStartStored` | `boolean` | `true` |
| `storeDir` | `String` | — |

```yaml
plugin.ngrok:
  enable: true
  authtoken: <<值>>
  metadata: <<值>>
  serverAddr: <<值>>
  caCert: <<值>>
  heartbeatInterval: <<值>>
  heartbeatTolerance: <<值>>
  type: "http"
  mode: "forward"
  domain: <<值>>
  subdomain: <<值>>
  remoteAddress: <<值>>
```
