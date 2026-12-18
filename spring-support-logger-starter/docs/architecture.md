# spring-support-logger-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 74 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 3"]
  L_Configuration["Configuration · 6"]
  L_AutoConfiguration["AutoConfiguration · 3"]
  L_Filter["Filter · 3"]
  L_Interceptor["Interceptor · 2"]
  L_Provider["Provider · 1"]
  L_Controller -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Filter
  L_Filter -.-> L_Interceptor
  L_Interceptor -.-> L_Provider
```

| 层 | 文件数 |
| --- | --- |
| Controller | 3 |
| Configuration | 6 |
| AutoConfiguration | 3 |
| Filter | 3 |
| Interceptor | 2 |
| Provider | 1 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_common_support["com.chua.starter.common.support · 41"]
  P_com_chua_starter_logger_appender["com.chua.starter.logger.appender · 8"]
  P_com_chua_starter_logger_store["com.chua.starter.logger.store · 8"]
  P_com_chua_starter_logger_server["com.chua.starter.logger.server · 7"]
  P_com_chua_starter_logger_client["com.chua.starter.logger.client · 3"]
  P_com_chua_starter_logger_event["com.chua.starter.logger.event · 3"]
  P_com_chua_starter_logger_config["com.chua.starter.logger.config · 1"]
  P_com_chua_starter_logger_constant["com.chua.starter.logger.constant · 1"]
  P_com_chua_starter_logger["com.chua.starter.logger · 1"]
  P_com_chua_starter_logger_properties["com.chua.starter.logger.properties · 1"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| ServiceInfoAutoConfiguration | `/service-info` | 1 | spring-support-logger-starter/src/main/java/com/chua/starter/common/support/serviceinfo/ServiceInfoAutoConfiguration.java |
| LoggerController | `/v2/logger` | 13 | spring-support-logger-starter/src/main/java/com/chua/starter/logger/server/LoggerController.java |
| LoggerDiagnosticController | `/v2/logger/trace/diagnostics` | 2 | spring-support-logger-starter/src/main/java/com/chua/starter/logger/server/LoggerDiagnosticController.java |
| LoggerSpanController | `/v2/logger/trace` | 2 | spring-support-logger-starter/src/main/java/com/chua/starter/logger/server/LoggerSpanController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.logger.LoggerAutoConfiguration`
- `com.chua.starter.common.support.log.TracePortalConfiguration`
- `com.chua.starter.common.support.log.MdcReactorPropagationConfiguration`

**SPI 索引**（`META-INF/extensions` / `services`）：

| 类型 | 接口 | 条目数 | 文件 |
| --- | --- | --- | --- |
| extensions | `com.chua.starter.common.support.watchlog.console.Console` | 1 | spring-support-logger-starter/src/main/resources/META-INF/extensions/com.chua.starter.common.support.watchlog.console.Console |

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
