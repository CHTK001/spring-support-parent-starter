# spring-support-ai-training-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `dataService` | `DataService` | TrainAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainAutoConfiguration.java:32 |
| `trainService` | `TrainService` | TrainAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainAutoConfiguration.java:49 |
| `trainController` | `TrainController` | TrainAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainAutoConfiguration.java:75 |
| `trainServiceInfoContributor` | `ServiceInfoContributor` | TrainAutoConfiguration | — | spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainAutoConfiguration.java:94 |

共 **4** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
