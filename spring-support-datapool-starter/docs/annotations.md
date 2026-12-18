# spring-support-datapool-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 15 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/nginx/spi/impl/LocalNginxExecutor.java:30`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/nginx/spi/impl/PosixNginxCommandProvider.java:18`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/nginx/spi/impl/SshNginxExecutor.java:17` |
| `@ConfigurationProperties` | 3 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/DatabaseBackupProperties.java:34`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/config/DatapoolProperties.java:12` |
| `@RestController` | 35 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/BulkImportController.java:35`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatabaseBackupController.java:58`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatasourceBlockQueryController.java:35` |
| `@Configuration` | 1 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/BackupQueueConfiguration.java:15` |
| `@AutoConfiguration` | 1 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/config/DatapoolAutoConfiguration.java:20` |
| `@Component` | 32 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/BackupDirSettings.java:30`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/BackupEventStreamRegistry.java:28`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/BackupOperLogRecorder.java:47` |
| `@Service` | 26 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/BackupPlanService.java:27`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/BackupQueueService.java:66`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/DatabaseBackupService.java:77` |
| `@Mapper` | 4 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/mapper/MsDatasourceApiMapper.java:13`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/mapper/MsJdbcDriverJarMapper.java:13`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/mapper/MsNginxDashboardMapper.java:13` |
| `@MapperScan` | 1 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/config/DatapoolAutoConfiguration.java:22` |
| `@ComponentScan` | 1 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/config/DatapoolAutoConfiguration.java:21` |
| `@Scheduled` | 15 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/BackupEventStreamRegistry.java:158`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/BackupPlanService.java:164`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/backup/BackupQueueConfiguration.java:9` |
| `@Permission` | 12 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DatabaseBackupController.java:157`<br>`spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/controller/DbController.java:272` |
| `@EventListener` | 2 | `spring-support-datapool-starter/src/main/java/com/chua/starter/datapool/support/operlog/DatasourceOperLogListener.java:29` |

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
