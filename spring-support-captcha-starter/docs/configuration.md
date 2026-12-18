# spring-support-captcha-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.captcha.external`（ExternalCaptchaConfiguration，spring-support-captcha-starter/src/main/java/com/chua/starter/captcha/support/configuration/ExternalCaptchaConfiguration.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enable` | `boolean` | — |
| `apiToken` | `String` | — |
| `apiUrl` | `String` | `CaptchaSetting.YESCAPTCHA_API_URL` |
| `connectTimeout` | `long` | `30000` |
| `readTimeout` | `long` | `30000` |
| `provider` | `String` | `"yescaptcha"` |

```yaml
plugin.captcha.external:
  enable: <<值>>
  apiToken: <<值>>
  apiUrl: CaptchaSetting.YESCAPTCHA_API_URL
  connectTimeout: 30000
  readTimeout: 30000
  provider: "yescaptcha"
```
