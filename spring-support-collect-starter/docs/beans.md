# spring-support-collect-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `collectSinkFactory` | `CollectSinkFactory` | CollectAutoConfiguration | `@ConditionalOnMissingBean(CollectSinkFactory.class)` | spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/CollectAutoConfiguration.java:79 |
| `collectFlowSchedulePort` | `CollectFlowSchedulePort` | CollectScheduleConfiguration | `@ConditionalOnMissingBean(CollectFlowSchedulePort.class)` | spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/CollectScheduleConfiguration.java:26 |
| `yamlMimeMappings` | `WebServerFactoryCustomizer<TomcatServletWebServerFactory>` | StaticResourceMimeConfiguration | — | spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/StaticResourceMimeConfiguration.java:37 |
| `collectFlowSchedulePort` | `CollectFlowSchedulePort` | CollectJobAutoConfiguration | `@ConditionalOnMissingBean(CollectFlowSchedulePort.class)` | spring-support-collect-starter/src/main/java/com/chua/starter/collectjob/CollectJobAutoConfiguration.java:32 |

共 **4** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
