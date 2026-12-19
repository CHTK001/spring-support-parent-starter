# spring-support-logger-arthas-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `loggerArthasClient` | `LoggerArthasClient` | LoggerArthasAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-logger-arthas-starter/src/main/java/com/chua/starter/logger/arthas/LoggerArthasAutoConfiguration.java:47 |
| `loggerArthasEventBridge` | `LoggerArthasClient` | LoggerArthasAutoConfiguration | `@ConditionalOnMissingBean(name = "loggerArthasEventBridge")` | spring-support-logger-arthas-starter/src/main/java/com/chua/starter/logger/arthas/LoggerArthasAutoConfiguration.java:65 |
| `loggerArthasAttachListener` | `ApplicationListener<ApplicationReadyEvent>` | LoggerArthasAutoConfiguration | `@ConditionalOnMissingBean(name = "loggerArthasAttachListener")` | spring-support-logger-arthas-starter/src/main/java/com/chua/starter/logger/arthas/LoggerArthasAutoConfiguration.java:86 |
| `loggerArthasCloseListener` | `ApplicationListener<ContextClosedEvent>` | LoggerArthasAutoConfiguration | `@ConditionalOnMissingBean(name = "loggerArthasCloseListener")` | spring-support-logger-arthas-starter/src/main/java/com/chua/starter/logger/arthas/LoggerArthasAutoConfiguration.java:107 |

共 **4** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
