# spring-support-oauth-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.oauth.ak-sk`（AkSkClientProperties，spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/signature/AkSkClientProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `ak` | `String` | — |
| `sk` | `String` | — |

```yaml
plugin.oauth.ak-sk:
  enabled: true
  ak: <<值>>
  sk: <<值>>
```
