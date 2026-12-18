# spring-support-sync-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `dataSyncMessageBridge` | `DataSyncMessageBridge` | SyncDataSyncConfiguration | — | spring-support-sync-starter/src/main/java/com/chua/starter/sync/datasync/SyncDataSyncConfiguration.java:119 |
| `dataSyncMessagePublisher` | `DataSyncMessagePublisher` | SyncDataSyncConfiguration | — | spring-support-sync-starter/src/main/java/com/chua/starter/sync/datasync/SyncDataSyncConfiguration.java:134 |
| `syncServer` | `SyncServer` | SyncAutoConfiguration | — | spring-support-sync-starter/src/main/java/com/chua/starter/sync/support/configuration/SyncAutoConfiguration.java:74 |
| `syncClient` | `SyncClient` | SyncAutoConfiguration | — | spring-support-sync-starter/src/main/java/com/chua/starter/sync/support/configuration/SyncAutoConfiguration.java:96 |
| `syncDataExchangeService` | `SyncDataExchangeService` | SyncAutoConfiguration | — | spring-support-sync-starter/src/main/java/com/chua/starter/sync/support/configuration/SyncAutoConfiguration.java:152 |
| `syncServiceInfoContributor` | `ServiceInfoContributor` | SyncAutoConfiguration | — | spring-support-sync-starter/src/main/java/com/chua/starter/sync/support/configuration/SyncAutoConfiguration.java:174 |

共 **6** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
