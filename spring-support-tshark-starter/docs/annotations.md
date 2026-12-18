# spring-support-tshark-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 2 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/config/TsharkInstallProperties.java:44`<br>`spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/config/TsharkRetentionProperties.java:33` |
| `@RestController` | 1 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/controller/TsharkCaptureController.java:47` |
| `@AutoConfiguration` | 1 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/config/TsharkAutoConfiguration.java:18` |
| `@Component` | 7 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/config/TsharkInstallProperties.java:43`<br>`spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/config/TsharkRetentionProperties.java:32`<br>`spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/runtime/TsharkInstallStreamRegistry.java:29` |
| `@Service` | 3 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/runtime/TsharkRuntime.java:57`<br>`spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/service/impl/TsharkCaptureService.java:80`<br>`spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/service/impl/TsharkPushService.java:26` |
| `@Mapper` | 2 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/mapper/MsTsharkPacketMapper.java:18`<br>`spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/mapper/MsTsharkSessionMapper.java:12` |
| `@MapperScan` | 1 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/config/TsharkAutoConfiguration.java:20` |
| `@ComponentScan` | 1 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/config/TsharkAutoConfiguration.java:19` |
| `@Scheduled` | 3 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/runtime/TsharkInstallStreamRegistry.java:184`<br>`spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/runtime/TsharkPacketStreamRegistry.java:204`<br>`spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/scheduler/TsharkRetentionCleanupScheduler.java:42` |
| `@EventListener` | 1 | `spring-support-tshark-starter/src/main/java/com/chua/starter/tshark/support/runtime/TsharkRuntime.java:196` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
