# spring-support-scatter-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `scatterMemberEventHistory` | `ScatterMemberEventHistory` | ScatterManagementConfiguration | — | spring-support-scatter-starter/src/main/java/com/chua/starter/scatter/support/configuration/ScatterManagementConfiguration.java:40 |
| `scatterManagementController` | `ScatterManagementController` | ScatterManagementConfiguration | — | spring-support-scatter-starter/src/main/java/com/chua/starter/scatter/support/configuration/ScatterManagementConfiguration.java:56 |
| `scatterAdminController` | `ScatterAdminController` | ScatterManagementConfiguration | `@ConditionalOnProperty(prefix = ScatterProperties.PREFIX + ".management", name = "write-enabled", havingValue = "true")` | spring-support-scatter-starter/src/main/java/com/chua/starter/scatter/support/configuration/ScatterManagementConfiguration.java:80 |
| `scatterMemberEventBridge` | `ScatterMemberEventBridge` | ScatterManagementConfiguration | — | spring-support-scatter-starter/src/main/java/com/chua/starter/scatter/support/configuration/ScatterManagementConfiguration.java:103 |

共 **4** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
