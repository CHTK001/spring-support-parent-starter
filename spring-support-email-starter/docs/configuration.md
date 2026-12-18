# spring-support-email-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.email.tracking`（MailTrackingProperties，spring-support-email-starter/src/main/java/com/chua/starter/email/support/mail/tracking/MailTrackingProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `baseUrl` | `String` | `""` |
| `storeDir` | `String` | `""` |
| `maxRecords` | `int` | `2000` |

```yaml
plugin.email.tracking:
  enabled: true
  baseUrl: ""
  storeDir: ""
  maxRecords: 2000
```
