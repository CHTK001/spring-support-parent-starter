# spring-support-configcenter-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `configCenter` | `ConfigCenter` | ConfigValueAutoConfiguration | — | spring-support-configcenter-starter/src/main/java/com/chua/starter/configcenter/support/configuration/ConfigValueAutoConfiguration.java:44 |
| `configValueBeanPostProcessor` | `ConfigValueBeanPostProcessor` | ConfigValueAutoConfiguration | — | spring-support-configcenter-starter/src/main/java/com/chua/starter/configcenter/support/configuration/ConfigValueAutoConfiguration.java:66 |
| `valueAnnotationBeanPostProcessor` | `ValueAnnotationBeanPostProcessor` | ConfigValueAutoConfiguration | — | spring-support-configcenter-starter/src/main/java/com/chua/starter/configcenter/support/configuration/ConfigValueAutoConfiguration.java:99 |
| `configCenterModuleEnvironment` | `ModuleEnvironmentRegistration` | ConfigValueAutoConfiguration | — | spring-support-configcenter-starter/src/main/java/com/chua/starter/configcenter/support/configuration/ConfigValueAutoConfiguration.java:127 |
| `configCenterServiceInfoContributor` | `ServiceInfoContributor` | ConfigValueAutoConfiguration | — | spring-support-configcenter-starter/src/main/java/com/chua/starter/configcenter/support/configuration/ConfigValueAutoConfiguration.java:147 |

共 **5** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
