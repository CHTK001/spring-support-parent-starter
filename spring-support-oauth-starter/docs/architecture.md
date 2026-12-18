# spring-support-oauth-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 102 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 1"]
  L_Service["Service · 3"]
  L_Entity["Entity · 5"]
  L_Configuration["Configuration · 3"]
  L_AutoConfiguration["AutoConfiguration · 1"]
  L_Filter["Filter · 3"]
  L_Interceptor["Interceptor · 3"]
  L_Provider["Provider · 5"]
  L_Controller -.-> L_Service
  L_Service -.-> L_Entity
  L_Entity -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Filter
  L_Filter -.-> L_Interceptor
  L_Interceptor -.-> L_Provider
```

| 层 | 文件数 |
| --- | --- |
| Controller | 1 |
| Service | 3 |
| Entity | 5 |
| Configuration | 3 |
| AutoConfiguration | 1 |
| Filter | 3 |
| Interceptor | 3 |
| Provider | 5 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_oauth_client["com.chua.starter.oauth.client · 102"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| OAuthWhitelistController | `/oauth/whitelist` | 3 | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/controller/OAuthWhitelistController.java |
| OauthExceptionAdvice | `/` | 0 | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/exception/OauthExceptionAdvice.java |
| LocalLoginPageProvider | `/` | 1 | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/provider/LocalLoginPageProvider.java |
| UserStatisticProvider | `/v1/users` | 5 | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/provider/UserStatisticProvider.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.oauth.client.support.configuration.AuthClientConfiguration`
- `com.chua.starter.oauth.client.support.signature.AkSkClientAutoConfiguration`

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
