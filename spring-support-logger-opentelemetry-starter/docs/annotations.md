# spring-support-logger-opentelemetry-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 1 | `spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryProperties.java:21` |
| `@AutoConfiguration` | 2 | `spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryAutoConfiguration.java:33`<br>`spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryWebAutoConfiguration.java:21` |
| `@ConditionalOnProperty` | 3 | `spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryAutoConfiguration.java:36`<br>`spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryWebAutoConfiguration.java:24` |
| `@ConditionalOnClass` | 2 | `spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryAutoConfiguration.java:35`<br>`spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryWebAutoConfiguration.java:23` |
| `@ConditionalOnMissingBean` | 2 | `spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryAutoConfiguration.java:46`<br>`spring-support-logger-opentelemetry-starter/src/main/java/com/chua/starter/logger/opentelemetry/LoggerOpenTelemetryWebAutoConfiguration.java:36` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
