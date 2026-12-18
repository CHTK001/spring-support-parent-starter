# spring-support-filesystem-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 13 | `spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/spi/FileStorageImageFilterProvider.java:19`<br>`spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/spi/FileStorageRemoteReader.java:30`<br>`spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/spi/FileStorageUrlPreviewProvider.java:25` |
| `@ConfigurationProperties` | 3 | `spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/properties/FileStorageProperties.java:59`<br>`spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/properties/FileStorageServerProperties.java:48`<br>`spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/properties/FileStorageUploadProperties.java:35` |
| `@RestController` | 6 | `spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/controller/FileAssetController.java:37`<br>`spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/controller/FileCollabController.java:39`<br>`spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/controller/FileDirController.java:42` |
| `@Configuration` | 3 | `spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:48` |
| `@Component` | 1 | `spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/task/UploadTaskRepository.java:33` |
| `@Scheduled` | 1 | `spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:222` |
| `@Permission` | 1 | `spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/controller/FileDirController.java:71` |
| `@ConditionalOnProperty` | 6 | `spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:51` |
| `@ConditionalOnMissingBean` | 9 | `spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:74` |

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
