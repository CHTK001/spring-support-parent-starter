# spring-support-datasource-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 122 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 4"]
  L_Service["Service · 8"]
  L_Entity["Entity · 3"]
  L_Configuration["Configuration · 16"]
  L_AutoConfiguration["AutoConfiguration · 13"]
  L_Aspect["Aspect · 2"]
  L_Endpoint["Endpoint · 3"]
  L_Provider["Provider · 8"]
  L_Controller -.-> L_Service
  L_Service -.-> L_Entity
  L_Entity -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Aspect
  L_Aspect -.-> L_Endpoint
  L_Endpoint -.-> L_Provider
```

| 层 | 文件数 |
| --- | --- |
| Controller | 4 |
| Service | 8 |
| Entity | 3 |
| Configuration | 16 |
| AutoConfiguration | 13 |
| Aspect | 2 |
| Endpoint | 3 |
| Provider | 8 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_datasource_support["com.chua.starter.datasource.support · 32"]
  P_com_chua_starter_datasource_configuration["com.chua.starter.datasource.configuration · 18"]
  P_com_chua_starter_datasource_runtime["com.chua.starter.datasource.runtime · 17"]
  P_com_chua_starter_datasource_properties["com.chua.starter.datasource.properties · 14"]
  P_com_chua_starter_datasource_monitor["com.chua.starter.datasource.monitor · 12"]
  P_com_chua_starter_datasource_provider["com.chua.starter.datasource.provider · 7"]
  P_com_chua_starter_datasource_annotation["com.chua.starter.datasource.annotation · 4"]
  P_com_chua_datasource_support_partition["com.chua.datasource.support.partition · 3"]
  P_com_chua_starter_datasource_entity["com.chua.starter.datasource.entity · 3"]
  P_com_chua_starter_datasource_materialized["com.chua.starter.datasource.materialized · 3"]
  P_com_chua_starter_datasource_repository["com.chua.starter.datasource.repository · 3"]
  P_com_chua_starter_datasource_controller["com.chua.starter.datasource.controller · 2"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| DsMaterializedManagementController | `/ms/ds-runtime/materialized` | 4 | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/controller/DsMaterializedManagementController.java |
| DsPartitionManagementController | `/ms/ds-runtime/partition` | 3 | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/controller/DsPartitionManagementController.java |
| DsRuntimeController | `/ms/ds-runtime` | 22 | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/controller/DsRuntimeController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.datasource.configuration.DataSourceTransactionConfiguration`
- `com.chua.starter.datasource.configuration.DataSourceCatalogAutoConfiguration`
- `com.chua.starter.datasource.configuration.MaterializedRouteAutoConfiguration`
- `com.chua.starter.datasource.support.MethodPointcutAdvisor`
- `com.chua.starter.datasource.configuration.DataSourceScriptConfiguration`
- `com.chua.starter.datasource.support.DataSourceInspect`
- `com.chua.starter.datasource.configuration.DocumentAutoConfiguration`
- `com.chua.starter.datasource.monitor.SqlMonitorAutoConfiguration`
- `com.chua.starter.datasource.configuration.H2EngineAutoConfiguration`
- `com.chua.starter.datasource.configuration.CalciteAutoConfiguration`
- `com.chua.starter.datasource.configuration.ShardingAutoConfiguration`
- `com.chua.starter.datasource.configuration.SqliteEngineAutoConfiguration`
- `com.chua.starter.datasource.monitor.SqliteEngineEndpointAutoConfiguration`
- `com.chua.starter.datasource.endpoint.ConcurrentEndpoint`
- `com.chua.starter.datasource.runtime.DsRuntimeAutoConfiguration`
- `com.chua.starter.datasource.configuration.EngineCacheAutoConfiguration`

**SPI 索引**（`META-INF/extensions` / `services`）：

| 类型 | 接口 | 条目数 | 文件 |
| --- | --- | --- | --- |
| extensions | `com.chua.common.support.concurrent.dispatcher.DispatcherProvider` | 1 | spring-support-datasource-starter/src/main/resources/META-INF/extensions/com.chua.common.support.concurrent.dispatcher.DispatcherProvider |
| extensions | `com.chua.common.support.lang.datasource.kv.KvEngine` | 1 | spring-support-datasource-starter/src/main/resources/META-INF/extensions/com.chua.common.support.lang.datasource.kv.KvEngine |

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
