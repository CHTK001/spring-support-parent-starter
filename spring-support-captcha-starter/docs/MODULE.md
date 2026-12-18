# MODULE.md

模块：spring-support-captcha-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-captcha-starter｜构建：pom.xml｜最后更新：2026-12-18

## 1. 模块说明

验证码能力模块：把「图形验证码签发（`CaptchaProvider` 的 `/v1/captcha.jpg`、`/v1/captcha`）」「登录/验证码发送前的图形码校验（`LoginVerificationService`）」「第三方人机验证（阿里云/极验/腾讯/Turnstile，`ThirdPartyCaptchaService`）」和「外部打码服务（YesCaptcha / CaptchaRun，`ExternalCaptchaConfiguration`）」装配在一起，给宿主（system 登录链路等）直接消费。

- 上游：`spring-support-common-starter`（平台契约）、`utils-support-captcha-starter`（`CaptchaCodeStore` / `CaptchaVerifyResult` / `CaptchaVerifier` / `CaptchaParser` / `CaptchaSetting` 等底层验证码契约）、`spring-support-swagger-starter`（provided，注解）、`easy-captcha`（图形码生成）、`spring-boot-autoconfigure`、`spring-boot-webmvc`（`@RestController` / `HttpServletRequest`，不带容器）。
- 下游：当前仓内无模块声明依赖（`rg -l spring-support-captcha-starter --glob pom.xml` 只命中仓根 `<modules>` 与自身 POM）；宿主按需引入。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 4 个自动配置 —— `CaptchaConfiguration`、`ExternalCaptchaConfiguration`、`LoginVerificationConfiguration`、`ThirdPartyCaptchaConfiguration`。
- 与相邻模块的协作：只依赖 utils 层的验证码契约，不反向依赖 system/oauth；登录接口如何调用 `LoginVerificationService` 由宿主（`com.chua.starter.system`）决定，本模块不实现登录编排。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 图形验证码端点（jpg / base64） | 支持 | `provider/CaptchaProvider.java:63,92`，路径 `${plugin.captcha.context-path:/v1/}` |
| 多种图形码类型 | 支持 | `provider/{Spec,Gif,Chinese,ChineseGif,Arithmetic}CaptchaGenerator.java` 各自 `@Spi("spec|gif|chinese|chinese_gif|arithmetic")`，枚举 `constant/CaptchaTypeEnum` |
| 图形码签发与存档 | 支持 | `captcha/CaptchaIssuer.java:36,57`（`issue()` / `issue(type,length)`），默认 Bean 由 `LoginVerificationConfiguration#captchaIssuer` 提供 |
| 图形码校验 | 支持 | `captcha/LoginVerificationService.java:43` `verifyGraphical(key, code)`，依赖 `ObjectProvider<CaptchaCodeStore>` |
| TOTP 校验 | 支持 | `captcha/LoginVerificationService.java:54` `verifyTotp(secret, code)` |
| 第三方人机验证（aliyun/geetest/tencent/turnstile） | 支持 | `captcha/ThirdPartyCaptchaService.java:85,102`，服务商开关 `plugin.captcha.third-party.provider`，凭据齐全才 `isEnabled()` |
| 外部打码服务（yescaptcha / captcha-run） | 支持 | `configuration/ExternalCaptchaConfiguration.java:49,65,84`；`@ConditionalOnProperty(prefix="plugin.captcha.external", name="enable", matchIfMissing=false)` + 需要 `api-token` |
| 图形码端点开关 | 支持 | `CaptchaConfiguration` 的 `@ConditionalOnProperty(prefix="plugin.captcha", name="enable", matchIfMissing=true)`；`captchaProvider` Bean 条件同前缀但 `matchIfMissing` 见源码 |
| Spring MVC 容器 | 不支持（设计排除） | 只经 `spring-boot-webmvc` 使用 `@RestController` 注解类型，POM 不带 `spring-boot-starter-web`/Tomcat（R7/R9.1：容器由宿主决定） |
| 登录接口本身 | 不支持（归 system） | 本模块不提供登录/令牌端点，只提供 `LoginVerificationService` 供宿主调用 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| `com.chua.starter.captcha.support.provider.CaptchaGenerator` | `spec` | `SpecCaptchaGenerator` | spring-support-captcha-starter | 支持 | 类上 `@Spi("spec")`（`provider/SpecCaptchaGenerator.java:13`） |
| 同上 | `gif` | `GifCaptchaGenerator` | 同上 | 支持 | `@Spi("gif")` |
| 同上 | `chinese` | `ChineseCaptchaGenerator` | 同上 | 支持 | `@Spi("chinese")` |
| 同上 | `chinese_gif` | `ChineseGifCaptchaGenerator` | 同上 | 支持 | `@Spi("chinese_gif")` |
| 同上 | `arithmetic` | `ArithmeticCaptchaGenerator` | 同上 | 支持 | `@Spi("arithmetic")` |
| `utils-support-captcha-starter` 的验证码契约（`CaptchaCodeStore` / `CaptchaVerifier` / `CaptchaParser`） | — | 由 utils 与宿主提供 | 消费方 | 支持（消费） | `LoginVerificationService` 用 `ObjectProvider<CaptchaCodeStore>` 容忍缺失；`ExternalCaptchaConfiguration` 在 `@ConditionalOnClass(CaptchaParser.class)` 下取用 |

- 说明：本模块 `src/main/resources/META-INF` 下**只有** `spring/…AutoConfiguration.imports`，没有 `META-INF/extensions/` 索引文件；上面 5 个 `@Spi` 生成器目前靠 Spring 侧 `CaptchaIssuer` 直接实例化（`@Spi` 仅作类型语义标注），按 SPI 索引取用前需要补索引条目。

## 4. 任务：已完成

- ~~模块上下文文档与自动生成文档补齐~~（2026-12-18，证据：`docs/{architecture,dependencies,annotations,configuration,beans}.md` 由 `ops/gen-module-arch-docs.mjs` 生成；七章结构 + 编码校验通过）

## 5. 任务：进行中

- （无）

## 6. 任务：未完成

- `CaptchaGenerator` 的 `META-INF/extensions` 索引未建立（原因：当前无按 SPI 名取用生成器的调用方；前置：确认 `ServiceProvider.of(CaptchaGenerator).getExtension("gif")` 的消费场景）
- 第三方人机验证四家服务商**未做真实链路验收**（原因：需要各自的真实密钥；依据：仅静态检查 `ThirdPartyCaptchaService#isEnabled()` 的凭据门控）
- 图形码端点在本仓无下游依赖，未纳入宿主端到端验收（前置：由宿主引入并落登录页控件）

## 7. 上下文说明（大任务后必更新）

- 关键类：`CaptchaProvider`（`/v1/captcha.jpg`、`/v1/captcha` 两个端点）、`CaptchaIssuer`（生成 + base64）、`LoginVerificationService`（图形码 / TOTP / 第三方三种校验入口）、`ThirdPartyCaptchaService`（服务商门控与校验）、`ExternalCaptchaConfiguration`（打码服务）。
- 当前有效口径：模块级总开关 `plugin.captcha.enable`（`CaptchaProperties` 字段默认 true；`CaptchaConfiguration` 的门控 `matchIfMissing = true`）；第三方验证由 `plugin.captcha.third-party.provider` 选择服务商，`provider` 留空即不启用，`verify-login` / `verify-code-send` 分别控制登录与验证码发送是否前置拦截。
- 易踩坑：`ThirdPartyCaptchaService.isEnabled()` 只在对应服务商凭据齐全时为真——**开着 `verify-login=true` 却没配 provider 会把宿主登录锁死**（真实事故：194 monitor 登录恒回「请先完成人机验证」且页面无验证控件）；排查时先看 `plugin.captcha.third-party.provider` 与凭据，必要时 `plugin.captcha.enable=false`。
- 端点路径由 `plugin.captcha.context-path` 控制，默认 `/v1/`，与宿主其它 `/v1/**` 端点同域，注意路径冲突。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
