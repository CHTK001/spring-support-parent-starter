# spring-support-dispatcher-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 2 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/properties/DeadLetterProperties.java:32`<br>`spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/properties/QueueProperties.java:67` |
| `@Configuration` | 2 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/DeadLetterAutoConfiguration.java:29`<br>`spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:56` |
| `@AutoConfiguration` | 1 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/socket/SocketQueueAutoConfiguration.java:26` |
| `@Component` | 7 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/annotation/DeadLetterListener.java:14`<br>`spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/annotation/QueueEventListener.java:14`<br>`spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/annotation/QueueListener.java:13` |
| `@ComponentScan` | 1 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:59` |
| `@EventListener` | 2 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/audit/MessageAuditEvent.java:10`<br>`spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/listener/ApplicationEventToQueueListener.java:47` |
| `@Import` | 1 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/annotation/EnableMessageQueue.java:34` |
| `@ConditionalOnProperty` | 6 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/audit/MessageAuditInterceptor.java:27`<br>`spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/DeadLetterAutoConfiguration.java:31`<br>`spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:58` |
| `@ConditionalOnClass` | 1 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/socket/SocketQueueAutoConfiguration.java:27` |
| `@ConditionalOnMissingBean` | 11 | `spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:80`<br>`spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/socket/SocketQueueAutoConfiguration.java:42` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
