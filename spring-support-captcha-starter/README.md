# spring-support-captcha-starter

验证码能力 starter：图形验证码签发、登录/二次认证的验证码校验入口、第三方人机验证与外部打码服务。

2026-12-18 由 `spring-support-common-starter` 整体迁出（17 个源文件，包名 `com.chua.starter.captcha.support.*`，配置前缀 `plugin.captcha.*` 与端点路径不变）。

## 依赖坐标

```xml
<dependency>
  <groupId>com.chua</groupId>
  <artifactId>spring-support-captcha-starter</artifactId>
</dependency>
```

## 能力概览

| 能力 | 入口 | 说明 |
| --- | --- | --- |
| 图形验证码端点 | `CaptchaProvider`（`${plugin.captcha.context-path:/v1/}`） | 出题交给 `CaptchaIssuer`，答案存 `CaptchaCodeStore`，`verifyCodeKey` 是一次性标识 |
| 图形码生成器 | `CaptchaGenerator` SPI（`spec` / `gif` / `chinese` / `chinese_gif` / `arithmetic`） | 基于 `easy-captcha` |
| 图形码签发 | `CaptchaIssuer`（`issue()` / `issue(type, length)`） | `/v1/captcha` 与 system 的 `/v2/captcha` 共用 |
| 登录验证统一入口 | `LoginVerificationService` | 图形码、TOTP、第三方人机验证三类验证一个入口 |
| 第三方人机验证 | `ThirdPartyCaptchaService`（`plugin.captcha.third-party.*`） | 凭据齐全才 `isEnabled()`；门户与实现都在 utils `utils-support-captcha-starter` |
| 外部打码服务 | `ExternalCaptchaConfiguration`（`plugin.captcha.external.*`） | YesCaptcha / CaptchaRun，`enable=true` 且 `api-token` 非空才装配 |

## 自动配置

`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 四条：

- `com.chua.starter.captcha.support.configuration.CaptchaConfiguration`
- `com.chua.starter.captcha.support.configuration.ExternalCaptchaConfiguration`
- `com.chua.starter.captcha.support.configuration.LoginVerificationConfiguration`
- `com.chua.starter.captcha.support.configuration.ThirdPartyCaptchaConfiguration`

## 依赖

- `spring-support-common-starter`：平台契约（`ApiProperties` / `ServiceInfoRegistry`）
- `utils-support-captcha-starter`：验证码校验门户与 SPI（`CaptchaCodeStore` / `CaptchaVerifier` / `CaptchaParser` 等）
- `easy-captcha`：图形验证码生成器实现
- `spring-boot-autoconfigure`、`spring-boot-configuration-processor`（provided）、`spring-boot-webmvc`（`@RestController` 契约，不带容器）
- `spring-support-swagger-starter`（provided）：接口文档注解

## 文档

- [docs/MODULE.md](docs/MODULE.md)：模块上下文（功能矩阵 / SPI 矩阵 / 任务三段）
- [docs/architecture.md](docs/architecture.md) · [docs/dependencies.md](docs/dependencies.md) · [docs/annotations.md](docs/annotations.md) · [docs/configuration.md](docs/configuration.md) · [docs/beans.md](docs/beans.md)
