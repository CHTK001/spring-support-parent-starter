# spring-support-logger-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `serviceInfoController` | `ServiceInfoController` | ServiceInfoAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-logger-starter/src/main/java/com/chua/starter/common/support/serviceinfo/ServiceInfoAutoConfiguration.java:52 |
| `serviceInfoEndpointDetector` | `ServiceInfoEndpointDetector` | ServiceInfoAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/common/support/serviceinfo/ServiceInfoAutoConfiguration.java:74 |
| `serviceInfoBannerListener` | `ServiceInfoBannerListener` | ServiceInfoAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/common/support/serviceinfo/ServiceInfoAutoConfiguration.java:94 |
| `serviceInfoAuthenticationFilterRegistration` | `FilterRegistrationBean<ServiceInfoAuthenticationFilter>` | ServiceInfoAutoConfiguration | `@ConditionalOnProperty(name = "plugin.service-info.auth.enable", havingValue = "true")`<br>`@ConditionalOnMissingBean(name = "serviceInfoAuthenticationFilterRegistration")` | spring-support-logger-starter/src/main/java/com/chua/starter/common/support/serviceinfo/ServiceInfoAutoConfiguration.java:114 |
| `loggerEventCollector` | `LoggerEventCollector` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:97 |
| `loggerEventTransport` | `TcpLoggerTransport` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:105 |
| `loggerEventBatcher` | `LoggerEventBatcher` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:126 |
| `loggerAppenderLifecycle` | `LoggerAppenderLifecycle` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:138 |
| `loggerEventBus` | `LoggerEventBus` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:155 |
| `loggerEventStore` | `LoggerEventStore` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:163 |
| `loggerSseBroker` | `LoggerSseBroker` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:175 |
| `loggerTraceRegistry` | `LoggerTraceRegistry` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:183 |
| `loggerTraceStateStore` | `LoggerTraceStateStore` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:192 |
| `loggerTcpServer` | `LoggerTcpServer` | LoggerAutoConfiguration | — | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:200 |
| `loggerSpanController` | `LoggerSpanController` | LoggerAutoConfiguration | `@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)` | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:209 |
| `loggerDiagnosticController` | `LoggerDiagnosticController` | LoggerAutoConfiguration | `@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)` | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:216 |
| `loggerController` | `LoggerController` | LoggerAutoConfiguration | `@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)` | spring-support-logger-starter/src/main/java/com/chua/starter/logger/LoggerAutoConfiguration.java:226 |

共 **17** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
