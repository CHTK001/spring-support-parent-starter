# spring-support-datasource-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 2 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/support/dispatcher/JdbcDispatcherProvider.java:51`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/support/kv/SpringJdbcKvEngine.java:28` |
| `@ConfigurationProperties` | 15 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DataSourceScriptBeanPostProcessor.java:55`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DataSourceScriptConfiguration.java:94`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/monitor/SqlMonitorProperties.java:39` |
| `@RestController` | 3 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/controller/DsMaterializedManagementController.java:25`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/controller/DsPartitionManagementController.java:28`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/controller/DsRuntimeController.java:42` |
| `@Configuration` | 8 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/CalciteAutoConfiguration.java:51`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DocumentAutoConfiguration.java:34`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/H2EngineAutoConfiguration.java:45` |
| `@AutoConfiguration` | 9 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DataSourceCatalogAutoConfiguration.java:16`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DatasourceP2AutoConfiguration.java:27`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DataSourceScriptBeanPostProcessor.java:34` |
| `@Component` | 2 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/endpoint/ConcurrentEndpoint.java:52`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/support/MemberDataSourcePool.java:28` |
| `@Service` | 8 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/annotation/DSTransactional.java:26`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/calcite/CalciteFederationManager.java:42`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/materialized/DsMaterializedManagementService.java:39` |
| `@ComponentScan` | 1 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/DsRuntimeAutoConfiguration.java:26` |
| `@Scheduled` | 1 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/partition/DsPartitionAutoCreateService.java:50` |
| `@WebEndpoint` | 2 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/endpoint/ConcurrentEndpoint.java:54`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/monitor/SqliteEngineEndpoint.java:28` |
| `@Endpoint` | 1 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/monitor/SqlMonitorEndpoint.java:19` |
| `@EventListener` | 2 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/calcite/CalciteFederationManager.java:142`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/runtime/sharding/ShardingRuleManager.java:164` |
| `@Transactional` | 3 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/annotation/DSTransactional.java:10`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/H2EngineAutoConfiguration.java:80`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/SqliteEngineAutoConfiguration.java:78` |
| `@Aspect` | 1 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/support/DSTransactionalAspect.java:42` |
| `@ConditionalOnProperty` | 11 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/CalciteAutoConfiguration.java:52`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DatasourceP2AutoConfiguration.java:39`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DocumentAutoConfiguration.java:40` |
| `@ConditionalOnClass` | 17 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DataSourceCatalogAutoConfiguration.java:17`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DatasourceP2AutoConfiguration.java:58`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DataSourceTransactionConfiguration.java:51` |
| `@ConditionalOnMissingBean` | 28 | `spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/CalciteAutoConfiguration.java:58`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DataSourceCatalogAutoConfiguration.java:26`<br>`spring-support-datasource-starter/src/main/java/com/chua/starter/datasource/configuration/DatasourceP2AutoConfiguration.java:38` |

## 使用流程（按注解）

### `@Spi` 扩展点

1. 实现接口并在类上加 `@Spi("别名")`。
2. 在 `src/main/resources/META-INF/extensions/<接口全限定名>` 登记：`别名=实现类FQN`（或裸 FQN）。
3. 消费方用 `ServiceProvider.of(接口).getExtension("别名")` 取用；有构造参数时用 `getNewExtension("别名", args...)`。
4. 未登记索引的实现不会被发现（同包实现可被同包扫描发现）。

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
