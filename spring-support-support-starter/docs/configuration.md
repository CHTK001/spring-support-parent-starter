# spring-support-support-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.support`（SupportProperties，spring-support-support-starter/src/main/java/com/chua/starter/support/support/config/SupportProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `enabled` | `boolean` | `true` |
| `host` | `String` | `"0.0.0.0"` |
| `port` | `int` | `0` |
| `manifestSignSecret` | `String` | `""` |
| `privateKeyHex` | `String` | `""` |
| `appKeys` | `Map<String, String>` | `new LinkedHashMap<>()` |
| `authWindowMillis` | `long` | `5 * 60 * 1000L` |
| `sourcesBase64` | `Map<String, String>` | `new LinkedHashMap<>()` |
| `fragmentSize` | `int` | `8192` |
| `allowPlaintext` | `boolean` | `false` |
| `storeType` | `String` | `"memory"` |
| `storeDir` | `String` | `""` |
| `enabled` | `boolean` | `true` |
| `host` | `String` | `"127.0.0.1"` |
| `port` | `int` | `0` |
| `appKey` | `String` | `""` |
| `secret` | `String` | `""` |
| `manifestVerifySecret` | `String` | `""` |
| `publicKeyBinding` | `String` | `""` |
| `manifestMaxAgeMillis` | `long` | `5 * 60 * 1000L` |
| `maxSourceBytes` | `int` | `8 * 1024 * 1024` |
| `maxBackoffMillis` | `long` | `60_000L` |
| `intervalMillis` | `long` | `5000L` |
| `initialDelayMillis` | `long` | `500L` |
| `registrations` | `List<Registration>` | `new ArrayList<>()` |
| `objectId` | `String` | — |
| `marker` | `String` | `"dynamic"` |
| `args` | `List<Object>` | `new ArrayList<>()` |

```yaml
plugin.support:
  enabled: true
  enabled: true
  host: "0.0.0.0"
  port: 0
  manifestSignSecret: ""
  privateKeyHex: ""
  appKeys: new LinkedHashMap<>()
  authWindowMillis: 5 * 60 * 1000L
  sourcesBase64: new LinkedHashMap<>()
  fragmentSize: 8192
  allowPlaintext: false
  storeType: "memory"
```
