# spring-support-oauth-third-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 47 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 8"]
  L_Service["Service · 6"]
  L_ServiceImpl["ServiceImpl · 2"]
  L_Mapper["Mapper · 2"]
  L_Entity["Entity · 5"]
  L_Configuration["Configuration · 1"]
  L_AutoConfiguration["AutoConfiguration · 1"]
  L_Controller -.-> L_Service
  L_Service -.-> L_ServiceImpl
  L_ServiceImpl -.-> L_Mapper
  L_Mapper -.-> L_Entity
  L_Entity -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
```

| 层 | 文件数 |
| --- | --- |
| Controller | 8 |
| Service | 6 |
| ServiceImpl | 2 |
| Mapper | 2 |
| Entity | 5 |
| Configuration | 1 |
| AutoConfiguration | 1 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_sso_pojo["com.chua.starter.sso.pojo · 11"]
  P_com_chua_starter_sso_service["com.chua.starter.sso.service · 10"]
  P_com_chua_starter_sso_controller["com.chua.starter.sso.controller · 8"]
  P_com_chua_starter_sso_support["com.chua.starter.sso.support · 8"]
  P_com_chua_starter_entity_system["com.chua.starter.entity.system · 5"]
  P_com_chua_starter_sso_mapper["com.chua.starter.sso.mapper · 2"]
  P_com_chua_starter_sso_properties["com.chua.starter.sso.properties · 2"]
  P_com_chua_starter_sso_configuration["com.chua.starter.sso.configuration · 1"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| GiteeCallbackController | `/v2/third/login/gitee` | 2 | spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/callback/GiteeCallbackController.java |
| GithubCallbackController | `/v2/third/login/github` | 2 | spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/callback/GithubCallbackController.java |
| GoogleCallbackController | `/v2/third/login/google` | 2 | spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/callback/GoogleCallbackController.java |
| OidcCallbackController | `/v2/third/login/oidc` | 2 | spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/callback/OidcCallbackController.java |
| ThirdPartyPlatformCallbackController | `/v2/third/login/{platform}` | 2 | spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/callback/ThirdPartyPlatformCallbackController.java |
| WechatCallbackController | `/v2/third/login/wechat` | 2 | spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/callback/WechatCallbackController.java |
| ThirdLoginController | `/v2/user` | 9 | spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/ThirdLoginController.java |
| WechatMiniQrLoginController | `/v2/user/third/wechat_mini` | 5 | spring-support-oauth-third-starter/src/main/java/com/chua/starter/sso/controller/WechatMiniQrLoginController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.sso.configuration.SsoAutoConfiguration`

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
