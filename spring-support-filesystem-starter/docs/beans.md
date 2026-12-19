# spring-support-filesystem-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `fileStorageTemplate` | `FileStorageTemplate` | FileSystemAutoConfiguration | — | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:60 |
| `fileAssetService` | `FileAssetService` | FileSystemAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:73 |
| `fileAssetController` | `FileAssetController` | FileSystemAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:85 |
| `fileObjectController` | `FileObjectController` | FileSystemAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:98 |
| `fileDirController` | `FileDirController` | FileSystemAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:112 |
| `fileServerConfigController` | `FileServerConfigController` | FileSystemAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:126 |
| `fileSystemServiceInfoContributor` | `ServiceInfoContributor` | FileSystemAutoConfiguration | — | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:141 |
| `uploadTaskManager` | `UploadTaskManager` | FileSystemAutoConfiguration | — | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:177 |
| `uploadTaskController` | `UploadTaskController` | FileSystemAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:191 |
| `fileCollabStore` | `com.chua.starter.filesystem.support.collab.FileCollabStore` | FileSystemAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:207 |
| `fileCollabPersistence` | `com.chua.starter.filesystem.support.collab.FileCollabPersistence` | FileSystemAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:230 |
| `fileCollabController` | `FileCollabController` | FileSystemAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:258 |
| `fileServerManager` | `FileServerManager` | FileSystemAutoConfiguration | — | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:274 |
| `fileStorageEmbeddedFilter` | `FilterRegistrationBean<FileStorageEmbeddedFilter>` | FileSystemAutoConfiguration | `@ConditionalOnProperty(prefix = FileStorageServerProperties.PRE, name = "mode",` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:310 |
| `fileStorageServerLauncher` | `FileStorageServerLauncher` | FileSystemAutoConfiguration | `@ConditionalOnProperty(prefix = FileStorageServerProperties.PRE, name = "mode",` | spring-support-filesystem-starter/src/main/java/com/chua/starter/filesystem/support/config/FileSystemAutoConfiguration.java:361 |

共 **15** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
