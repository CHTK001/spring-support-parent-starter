# spring-support-datasource-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `calciteRegisterModePostProcessor` | `static BeanFactoryPostProcessor` | CalciteAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/CalciteAutoConfiguration.java:85 |
| `calciteDataSource` | `DataSource` | CalciteAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/CalciteAutoConfiguration.java:197 |
| `dataSourceCatalog` | `DataSourceCatalog` | DataSourceCatalogAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DataSourceCatalogAutoConfiguration.java:25 |
| `passwordDecryptor` | `PasswordDecryptor` | DatasourceP2AutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DatasourceP2AutoConfiguration.java:37 |
| `dataSourceHealthIndicator` | `DataSourceHealthIndicator` | DatasourceP2AutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DatasourceP2AutoConfiguration.java:57 |
| `gracefulShutdownListener` | `GracefulShutdownListener` | DatasourceP2AutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DatasourceP2AutoConfiguration.java:78 |
| `datasourceServiceInfoContributor` | `ServiceInfoContributor` | DatasourceP2AutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DatasourceP2AutoConfiguration.java:89 |
| `dataSourceScriptBeanPostProcessor` | `static DataSourceScriptBeanPostProcessor` | DataSourceScriptConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DataSourceScriptConfiguration.java:109 |
| `dataSourceDocumentService` | `DataSourceDocumentService` | DocumentAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DocumentAutoConfiguration.java:65 |
| `databaseGraphService` | `DatabaseGraphService` | DocumentAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DocumentAutoConfiguration.java:83 |
| `dataSourceDocumentController` | `DataSourceDocumentController` | DocumentAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DocumentAutoConfiguration.java:102 |
| `dataSourceDocumentHandler` | `DataSourceDocumentHandler` | DocumentAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DocumentAutoConfiguration.java:123 |
| `documentPathRegistrar` | `SmartInitializingSingleton` | DocumentAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DocumentAutoConfiguration.java:139 |
| `dsTransactionalAspect` | `DSTransactionalAspect` | DSTransactionalConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DSTransactionalConfiguration.java:28 |
| `cachingEngine` | `CachingEngine` | EngineCacheAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/EngineCacheAutoConfiguration.java:68 |
| `h2Engine` | `H2Engine` | H2EngineAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/H2EngineAutoConfiguration.java:69 |
| `h2DataSource` | `DataSource` | H2EngineAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/H2EngineAutoConfiguration.java:83 |
| `h2Flyway` | `Flyway` | H2EngineAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/H2EngineAutoConfiguration.java:114 |
| `h2CleanupPlugin` | `H2CleanupPlugin` | H2EngineAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/H2EngineAutoConfiguration.java:133 |
| `seataDataSourcePostProcessor` | `SeataDataSourcePostProcessor` | SeataAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/SeataAutoConfiguration.java:76 |
| `shardingDataSourceRegistrar` | `static ShardingDataSourceRegistrar` | ShardingAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/ShardingAutoConfiguration.java:51 |
| `sqliteEngine` | `SqliteEngine` | SqliteEngineAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/SqliteEngineAutoConfiguration.java:67 |
| `sqliteDataSource` | `DataSource` | SqliteEngineAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/SqliteEngineAutoConfiguration.java:81 |
| `sqliteEngineEndpoint` | `SqliteEngineEndpoint` | SqliteEngineEndpointAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/monitor/SqliteEngineEndpointAutoConfiguration.java:34 |
| `dataSourceSqlMonitor` | `DataSourceSqlMonitor` | SqlMonitorAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/monitor/SqlMonitorAutoConfiguration.java:64 |
| `sqlMonitorEndpoint` | `SqlMonitorEndpoint` | SqlMonitorAutoConfiguration | — | spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/monitor/SqlMonitorAutoConfiguration.java:90 |

共 **26** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
