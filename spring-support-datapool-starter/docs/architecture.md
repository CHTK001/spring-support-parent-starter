# spring-support-datapool-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 430 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 36"]
  L_Service["Service · 27"]
  L_ServiceImpl["ServiceImpl · 18"]
  L_Mapper["Mapper · 16"]
  L_Entity["Entity · 16"]
  L_DTO["DTO · 40"]
  L_Configuration["Configuration · 2"]
  L_AutoConfiguration["AutoConfiguration · 1"]
  L_Filter["Filter · 1"]
  L_Endpoint["Endpoint · 1"]
  L_Provider["Provider · 3"]
  L_Client["Client · 5"]
  L_Controller -.-> L_Service
  L_Service -.-> L_ServiceImpl
  L_ServiceImpl -.-> L_Mapper
  L_Mapper -.-> L_Entity
  L_Entity -.-> L_DTO
  L_DTO -.-> L_Configuration
  L_Configuration -.-> L_AutoConfiguration
  L_AutoConfiguration -.-> L_Filter
  L_Filter -.-> L_Endpoint
  L_Endpoint -.-> L_Provider
  L_Provider -.-> L_Client
```

| 层 | 文件数 |
| --- | --- |
| Controller | 36 |
| Service | 27 |
| ServiceImpl | 18 |
| Mapper | 16 |
| Entity | 16 |
| DTO | 40 |
| Configuration | 2 |
| AutoConfiguration | 1 |
| Filter | 1 |
| Endpoint | 1 |
| Provider | 3 |
| Client | 5 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_datapool_support["com.chua.starter.datapool.support · 430"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| BulkImportController | `/ms/monitor` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/BulkImportController.java |
| DatabaseBackupController | `/ms/datasource/database-backup` | 36 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatabaseBackupController.java |
| DatasourceBlockQueryController | `/` | 1 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatasourceBlockQueryController.java |
| DatasourceController | `/` | 11 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatasourceController.java |
| DatasourceMetricController | `/ms/datasource/metric` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatasourceMetricController.java |
| DatasourceOperLogController | `/ms/datasource/oper-log` | 1 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatasourceOperLogController.java |
| DatasourceSchemaController | `/` | 7 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatasourceSchemaController.java |
| DatasourceTunnelController | `/ms/datasource/tunnel` | 3 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatasourceTunnelController.java |
| DbConsoleController | `/ms/monitor/db` | 60 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DbConsoleController.java |
| DbController | `/v1/db` | 11 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DbController.java |
| DbDocumentController | `/ms/monitor/db/document` | 3 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DbDocumentController.java |
| DbSpiCapabilityController | `/ms/monitor/db` | 10 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DbSpiCapabilityController.java |
| ElasticsearchManageController | `/ms/monitor/elasticsearch` | 12 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/ElasticsearchManageController.java |
| EtcdManageController | `/ms/monitor/etcd` | 10 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/EtcdManageController.java |
| FileDbUploadController | `/ms/datasource/file-db` | 1 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/FileDbUploadController.java |
| InfluxDbDatasourceController | `/ms/datasource/influxdb` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/InfluxDbDatasourceController.java |
| InfluxdbManageController | `/ms/monitor/influxdb` | 10 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/InfluxdbManageController.java |
| JdbcDatasourceController | `/ms/datasource/jdbc` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/JdbcDatasourceController.java |
| JdbcDriverJarController | `/ms/datasource/jdbc-driver` | 3 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/JdbcDriverJarController.java |
| MiddlewareManageController | `/ms/monitor/middleware` | 7 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/MiddlewareManageController.java |
| MongoDatasourceController | `/ms/datasource/mongodb` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/MongoDatasourceController.java |
| MongoManageController | `/ms/monitor/mongodb` | 6 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/MongoManageController.java |
| NacosDatasourceController | `/ms/datasource/nacos` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/NacosDatasourceController.java |
| NacosManageController | `/ms/monitor/nacos` | 13 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/NacosManageController.java |
| Neo4jDatasourceController | `/ms/datasource/neo4j` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/Neo4jDatasourceController.java |
| Neo4jManageController | `/ms/monitor/neo4j` | 4 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/Neo4jManageController.java |
| NginxDatasourceController | `/ms/datasource/nginx` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/NginxDatasourceController.java |
| NginxManageController | `/ms/monitor/nginx` | 37 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/NginxManageController.java |
| PrometheusManageController | `/ms/monitor/prometheus` | 20 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/PrometheusManageController.java |
| RedisDatasourceController | `/ms/datasource/redis` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/RedisDatasourceController.java |
| RedisManageController | `/ms/monitor/redis-manage` | 20 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/RedisManageController.java |
| SkywalkingManageController | `/ms/monitor/skywalking` | 11 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/SkywalkingManageController.java |
| SyncTaskController | `/ms/monitor/datasync` | 18 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/SyncTaskController.java |
| ZookeeperDatasourceController | `/ms/datasource/zookeeper` | 2 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/ZookeeperDatasourceController.java |
| ZookeeperManageController | `/ms/monitor/zookeeper` | 9 | spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/ZookeeperManageController.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.datapool.support.config.DatapoolAutoConfiguration`

**SPI 索引**（`META-INF/extensions` / `services`）：

| 类型 | 接口 | 条目数 | 文件 |
| --- | --- | --- | --- |
| extensions | `com.chua.starter.datapool.support.spi.cdc.CdcCapabilityProbe` | 2 | spring-support-datapool-starter/src/main/resources/META-INF/extensions/com.chua.starter.datapool.support.spi.cdc.CdcCapabilityProbe |
| extensions | `com.chua.starter.datapool.support.spi.connector.DatasourceConnector` | 5 | spring-support-datapool-starter/src/main/resources/META-INF/extensions/com.chua.starter.datapool.support.spi.connector.DatasourceConnector |

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
