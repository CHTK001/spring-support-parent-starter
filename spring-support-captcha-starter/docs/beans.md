# spring-support-captcha-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `captchaProvider` | `CaptchaProvider` | CaptchaConfiguration | `@ConditionalOnMissingBean`<br>`@ConditionalOnProperty(prefix = CaptchaProperties.PRE, name = "enable", havingValue = "true", matchIfMissing = true)` | spring-support-captcha-starter/src/main/java/com/chua/starter/captcha/support/configuration/CaptchaConfiguration.java:35 |
| `captchaSetting` | `CaptchaSetting` | ExternalCaptchaConfiguration | `@ConditionalOnProperty(prefix = "plugin.captcha.external", name = "api-token")` | spring-support-captcha-starter/src/main/java/com/chua/starter/captcha/support/configuration/ExternalCaptchaConfiguration.java:43 |
| `yesCaptchaParser` | `CaptchaParser` | ExternalCaptchaConfiguration | `@ConditionalOnProperty(prefix = "plugin.captcha.external", name = "provider", havingValue = "yescaptcha", matchIfMissing = true)` | spring-support-captcha-starter/src/main/java/com/chua/starter/captcha/support/configuration/ExternalCaptchaConfiguration.java:58 |
| `captchaRunParser` | `CaptchaParser` | ExternalCaptchaConfiguration | `@ConditionalOnProperty(prefix = "plugin.captcha.external", name = "provider", havingValue = "captcha-run")` | spring-support-captcha-starter/src/main/java/com/chua/starter/captcha/support/configuration/ExternalCaptchaConfiguration.java:77 |
| `captchaCodeStore` | `CaptchaCodeStore` | LoginVerificationConfiguration | `@ConditionalOnMissingBean` | spring-support-captcha-starter/src/main/java/com/chua/starter/captcha/support/configuration/LoginVerificationConfiguration.java:38 |
| `captchaIssuer` | `CaptchaIssuer` | LoginVerificationConfiguration | `@ConditionalOnMissingBean` | spring-support-captcha-starter/src/main/java/com/chua/starter/captcha/support/configuration/LoginVerificationConfiguration.java:51 |
| `loginVerificationService` | `LoginVerificationService` | LoginVerificationConfiguration | `@ConditionalOnMissingBean` | spring-support-captcha-starter/src/main/java/com/chua/starter/captcha/support/configuration/LoginVerificationConfiguration.java:64 |
| `thirdPartyCaptchaService` | `ThirdPartyCaptchaService` | ThirdPartyCaptchaConfiguration | `@ConditionalOnMissingBean` | spring-support-captcha-starter/src/main/java/com/chua/starter/captcha/support/configuration/ThirdPartyCaptchaConfiguration.java:37 |

共 **8** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
