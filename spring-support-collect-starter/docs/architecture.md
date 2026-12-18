# spring-support-collect-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 181 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 14"]
  L_Service["Service · 14"]
  L_ServiceImpl["ServiceImpl · 14"]
  L_Mapper["Mapper · 13"]
  L_Entity["Entity · 13"]
  L_VO["VO · 17"]
  L_DTO["DTO · 9"]
  L_Configuration["Configuration · 4"]
  L_AutoConfiguration["AutoConfiguration · 2"]
  L_Job["Job · 1"]
  L_Provider["Provider · 2"]
  L_Controller -.-> L_Service
  L_Service -.-> L_ServiceImpl
  L_ServiceImpl -.-> L_Mapper
  L_Mapper -.-> L_Entity
  L_Entity -.-> L_VO
  L_VO -.-> L_DTO
  L_DTO -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Job
  L_Job -.-> L_Provider
```

| 层 | 文件数 |
| --- | --- |
| Controller | 14 |
| Service | 14 |
| ServiceImpl | 14 |
| Mapper | 13 |
| Entity | 13 |
| VO | 17 |
| DTO | 9 |
| Configuration | 4 |
| AutoConfiguration | 2 |
| Job | 1 |
| Provider | 2 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_collect_engine["com.chua.starter.collect.engine · 50"]
  P_com_chua_starter_collect_service["com.chua.starter.collect.service · 28"]
  P_com_chua_starter_collect_vo["com.chua.starter.collect.vo · 17"]
  P_com_chua_starter_collect_controller["com.chua.starter.collect.controller · 14"]
  P_com_chua_starter_collect_entity["com.chua.starter.collect.entity · 13"]
  P_com_chua_starter_collect_mapper["com.chua.starter.collect.mapper · 13"]
  P_com_chua_starter_collect_dto["com.chua.starter.collect.dto · 11"]
  P_com_chua_starter_collect_support["com.chua.starter.collect.support · 10"]
  P_com_chua_starter_collect_store["com.chua.starter.collect.store · 6"]
  P_com_chua_starter_collect_schedule["com.chua.starter.collect.schedule · 5"]
  P_com_chua_starter_collect_notify["com.chua.starter.collect.notify · 4"]
  P_com_chua_starter_collectjob["com.chua.starter.collectjob · 4"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| CollectAlertRuleController | `/v2/collect/alert-rule` | 5 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectAlertRuleController.java |
| CollectCategoryController | `/v2/collect/category` | 5 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectCategoryController.java |
| CollectDatasourceController | `/v2/collect/datasource` | 8 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectDatasourceController.java |
| CollectDesignerController | `/v2/collect/designer` | 6 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectDesignerController.java |
| CollectExecutionController | `/v2/collect/execution` | 5 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectExecutionController.java |
| CollectFieldController | `/v2/collect/field` | 2 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectFieldController.java |
| CollectFlowController | `/v2/collect/flow` | 10 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectFlowController.java |
| CollectFlowVersionController | `/v2/collect/flow-version` | 4 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectFlowVersionController.java |
| CollectFunctionController | `/v2/collect/function` | 5 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectFunctionController.java |
| CollectNoticeController | `/v2/collect/notice` | 6 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectNoticeController.java |
| CollectRecordController | `/v2/collect/record` | 8 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectRecordController.java |
| CollectSettingsController | `/v2/collect/settings` | 3 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectSettingsController.java |
| CollectTaskController | `/v2/collect/task` | 9 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectTaskController.java |
| CollectVariableController | `/v2/collect/variable` | 4 | spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectVariableController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.collect.configuration.CollectAutoConfiguration`
- `com.chua.starter.collectjob.CollectJobAutoConfiguration`
- `com.chua.starter.collect.configuration.CollectScheduleConfiguration`

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
