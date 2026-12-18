# spring-support-asynctask-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `taskEngine` | `TaskEngine` | AsyncTaskAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskAutoConfiguration.java:44 |
| `asyncTaskEventBridge` | `AsyncTaskEventBridge` | AsyncTaskBridgeConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskBridgeConfiguration.java:30 |
| `asyncTaskController` | `AsyncTaskController` | AsyncTaskConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java:42 |
| `asyncTaskSseController` | `AsyncTaskSseController` | AsyncTaskConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java:54 |
| `asyncTaskListenerBinder` | `AsyncTaskListenerBinder` | AsyncTaskConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java:70 |
| `asyncTaskRecoveryRunner` | `AsyncTaskRecoveryRunner` | AsyncTaskConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java:85 |
| `asyncTaskMapper` | `MapperFactoryBean<AsyncTaskMapper>` | AsyncTaskMybatisConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskMybatisConfiguration.java:35 |
| `asyncTaskStore` | `TaskStore` | AsyncTaskMybatisConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskMybatisConfiguration.java:49 |
| `fileTaskStore` | `TaskStore` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:86 |
| `taskStoreMapper` | `MapperFactoryBean<TaskStoreMapper>` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:110 |
| `dbTaskStore` | `TaskStore` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:124 |
| `nodeTable` | `NodeTable` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:137 |
| `taskManager` | `TaskManager` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:149 |
| `resultBuffer` | `ResultBuffer` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:169 |
| `taskExecutorRegistry` | `TaskExecutorRegistry` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:180 |
| `dispatcherProvider` | `DispatcherProvider` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:194 |
| `resultJournal` | `ResultJournal` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:217 |
| `taskDistributionStream` | `com.chua.starter.taskdistribution.support.stream.TaskDistributionStream` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:250 |
| `resultWriteBack` | `ResultWriteBack` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:257 |
| `localTaskDispatchClient` | `LocalTaskDispatchClient` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:301 |
| `taskDispatchClient` | `TaskDispatchClient` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:318 |
| `taskDistributionScatterNodeSynchronizer` | `ScatterNodeSynchronizer` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:353 |
| `dispatchTaskHandler` | `DispatchTaskHandler` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:370 |
| `taskDistributionInitializer` | `ApplicationRunner` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:425 |
| `taskDistributionNodeKeepalive` | `NodeKeepalive` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:459 |
| `taskDistributionServiceInfoContributor` | `ServiceInfoContributor` | TaskDistributionAutoConfiguration | — | spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/configuration/TaskDistributionAutoConfiguration.java:471 |

共 **26** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
