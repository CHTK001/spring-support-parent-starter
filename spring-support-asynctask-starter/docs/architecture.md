# spring-support-asynctask-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 22 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 3"]
  L_Mapper["Mapper · 2"]
  L_Entity["Entity · 1"]
  L_Configuration["Configuration · 5"]
  L_AutoConfiguration["AutoConfiguration · 2"]
  L_Controller -.-> L_Mapper
  L_Mapper -.-> L_Entity
  L_Entity -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
```

| 层 | 文件数 |
| --- | --- |
| Controller | 3 |
| Mapper | 2 |
| Entity | 1 |
| Configuration | 5 |
| AutoConfiguration | 2 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_asynctask_support["com.chua.starter.asynctask.support · 14"]
  P_com_chua_starter_taskdistribution_support["com.chua.starter.taskdistribution.support · 8"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| AsyncTaskConfiguration | `/` | 0 | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java |
| AsyncTaskController | `/v2/asynctask` | 10 | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskController.java |
| AsyncTaskSseController | `/v2/asynctask` | 1 | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskSseController.java |
| TaskDistributionController | `/v2/taskdistribution` | 13 | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/controller/TaskDistributionController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.asynctask.support.AsyncTaskAutoConfiguration`
- `com.chua.starter.asynctask.support.AsyncTaskBridgeConfiguration`
- `com.chua.starter.asynctask.support.AsyncTaskConfiguration`
- `com.chua.starter.asynctask.support.AsyncTaskMybatisConfiguration`
- `com.chua.starter.taskdistribution.support.configuration.TaskDistributionAutoConfiguration`

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
