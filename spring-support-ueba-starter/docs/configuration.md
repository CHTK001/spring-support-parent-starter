# spring-support-ueba-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.ueba`（UebaProperties，spring-support-ueba-starter/src/main/java/com/chua/starter/ueba/configuration/UebaProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `llm` | `boolean` | `true` |
| `configResource` | `String` | `"ueba-config.yaml"` |
| `configPath` | `String` | `""` |
| `modelDir` | `String` | `""` |

```yaml
plugin.ueba:
  enabled: true
  llm: true
  configResource: "ueba-config.yaml"
  configPath: ""
  modelDir: ""
```
