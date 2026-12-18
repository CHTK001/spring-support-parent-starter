# spring-support-common-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 311 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 3"]
  L_Service["Service · 6"]
  L_ServiceImpl["ServiceImpl · 1"]
  L_Configuration["Configuration · 22"]
  L_AutoConfiguration["AutoConfiguration · 4"]
  L_Filter["Filter · 6"]
  L_Interceptor["Interceptor · 2"]
  L_Provider["Provider · 9"]
  L_Client["Client · 1"]
  L_Controller -.-> L_Service
  L_Service -.-> L_ServiceImpl
  L_ServiceImpl -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Filter
  L_Filter -.-> L_Interceptor
  L_Interceptor -.-> L_Provider
  L_Provider -.-> L_Client
```

| 层 | 文件数 |
| --- | --- |
| Controller | 3 |
| Service | 6 |
| ServiceImpl | 1 |
| Configuration | 22 |
| AutoConfiguration | 4 |
| Filter | 6 |
| Interceptor | 2 |
| Provider | 9 |
| Client | 1 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_common_support["com.chua.starter.common.support · 311"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| ApiPlatform | `/api/admin` | 2 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/annotations/ApiPlatform.java |
| CodecCapabilityController | `/v2/codec` | 3 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/codec/CodecCapabilityController.java |
| ApiRequestDecodeBodyAdvice | `/` | 0 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/decode/ApiRequestDecodeBodyAdvice.java |
| ApiResponseEncodeResponseBodyAdvice | `/` | 0 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/encode/ApiResponseEncodeResponseBodyAdvice.java |
| ApiFeatureController | `${plugin.api.feature.path:/api/features}` | 9 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/feature/ApiFeatureController.java |
| PolicyController | `/v2/policy-center` | 15 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyController.java |
| ApiExceptionAdvice | `/` | 0 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/response/ApiExceptionAdvice.java |
| ApiUniformResponseBodyAdvice | `/` | 0 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/response/ApiUniformResponseBodyAdvice.java |
| DataAccessExceptionAdvice | `/` | 0 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/response/DataAccessExceptionAdvice.java |
| CaptchaProvider | `${plugin.captcha.context-path:/v1/}` | 2 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/provider/CaptchaProvider.java |
| OptionalProvider | `/v1/option` | 3 | spring-support-common-starter/src/main/java/com/chua/starter/common/support/provider/OptionalProvider.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.common.support.configuration.MessageConverterWebMvcConfigurer`
- `com.chua.starter.common.support.configuration.ResourceWebMvcConfigurer`
- `com.chua.starter.common.support.configuration.AsyncThreadPoolConfiguration`
- `com.chua.starter.common.support.configuration.TypeConverterRegisterConfiguration`
- `com.chua.starter.common.support.jackson.configuration.JacksonConfiguration`
- `com.chua.starter.common.support.configuration.CaptchaConfiguration`
- `com.chua.starter.common.support.configuration.ExternalCaptchaConfiguration`
- `com.chua.starter.common.support.configuration.LoginVerificationConfiguration`
- `com.chua.starter.common.support.configuration.ThirdPartyCaptchaConfiguration`
- `com.chua.starter.common.support.configuration.ProjectConfiguration`
- `com.chua.starter.common.support.configuration.CommonConfiguration`
- `com.chua.starter.common.support.api.configuration.ApiConfiguration`
- `com.chua.starter.common.support.api.configuration.ApiFilterConfiguration`
- `com.chua.starter.common.support.api.cors.ApiCorsConfiguration`
- `com.chua.starter.common.support.api.permission.PermissionControlConfiguration`
- `com.chua.starter.common.support.api.feature.ApiFeatureConfiguration`
- `com.chua.starter.common.support.api.sniff.BotSniffAutoConfiguration`
- `com.chua.starter.common.support.actuator.ActuatorConfiguration`
- `com.chua.starter.common.support.api.policy.PolicyAutoConfiguration`
- `com.chua.starter.common.support.configuration.security.RequestFingerprintAutoConfiguration`
- `com.chua.starter.common.support.api.codec.CodecCapabilityAutoConfiguration`

**SPI 索引**（`META-INF/extensions` / `services`）：

| 类型 | 接口 | 条目数 | 文件 |
| --- | --- | --- | --- |
| extensions | `com.chua.common.support.concurrent.dispatcher.DispatcherProvider` | 1 | spring-support-common-starter/src/main/resources/META-INF/extensions/com.chua.common.support.concurrent.dispatcher.DispatcherProvider |
| extensions | `com.chua.common.support.lang.ast.ExpressionParser` | 1 | spring-support-common-starter/src/main/resources/META-INF/extensions/com.chua.common.support.lang.ast.ExpressionParser |
| extensions | `com.chua.common.support.network.client.spi.HttpClientExecutor` | 1 | spring-support-common-starter/src/main/resources/META-INF/extensions/com.chua.common.support.network.client.spi.HttpClientExecutor |
| extensions | `com.chua.common.support.network.invoker.Invoker` | 2 | spring-support-common-starter/src/main/resources/META-INF/extensions/com.chua.common.support.network.invoker.Invoker |
| extensions | `com.chua.starter.common.support.api.hotupdate.HotUpdateConfigParser` | 1 | spring-support-common-starter/src/main/resources/META-INF/extensions/com.chua.starter.common.support.api.hotupdate.HotUpdateConfigParser |
| extensions | `com.chua.starter.common.support.api.hotupdate.HotUpdateRefresher` | 1 | spring-support-common-starter/src/main/resources/META-INF/extensions/com.chua.starter.common.support.api.hotupdate.HotUpdateRefresher |
| extensions | `com.chua.starter.common.support.media.formatter.Formatter` | 2 | spring-support-common-starter/src/main/resources/META-INF/extensions/com.chua.starter.common.support.media.formatter.Formatter |
| extensions | `com.chua.starter.common.support.media.MediaTypeHandler` | 1 | spring-support-common-starter/src/main/resources/META-INF/extensions/com.chua.starter.common.support.media.MediaTypeHandler |

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
