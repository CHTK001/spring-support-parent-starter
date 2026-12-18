# spring-support-datalake-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 9 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 2"]
  L_Configuration["Configuration · 1"]
  L_AutoConfiguration["AutoConfiguration · 1"]
  L_Controller -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
```

| 层 | 文件数 |
| --- | --- |
| Controller | 2 |
| Configuration | 1 |
| AutoConfiguration | 1 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_datalake_service["com.chua.starter.datalake.service · 4"]
  P_com_chua_starter_datalake_configuration["com.chua.starter.datalake.configuration · 3"]
  P_com_chua_starter_datalake_collector["com.chua.starter.datalake.collector · 1"]
  P_com_chua_starter_datalake_controller["com.chua.starter.datalake.controller · 1"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| DatalakeManageController | `/v2/datalake` | 15 | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/controller/DatalakeManageController.java |
| DlServiceController | `/v2/datalake` | 13 | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/service/DlServiceController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.datalake.configuration.DatalakeManageAutoConfiguration`

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
