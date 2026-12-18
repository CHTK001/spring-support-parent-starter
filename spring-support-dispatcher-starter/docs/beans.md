# spring-support-dispatcher-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `deadLetterTemplate` | `DeadLetterTemplate` | DeadLetterAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/DeadLetterAutoConfiguration.java:46 |
| `messageQueueTemplates` | `MessageQueueTemplates` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:79 |
| `messageTemplate` | `MessageQueueTemplate` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:113 |
| `gzipMessageConverter` | `MessageConverter` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:155 |
| `duplicateMessageFilter` | `MessageFilter` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:166 |
| `semaphoreMessageRateLimiter` | `MessageRateLimiter` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:177 |
| `loggingMessageInterceptor` | `MessageInterceptor` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:188 |
| `metricsMessageInterceptor` | `MessageInterceptor` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:199 |
| `messageTraceInterceptor` | `MessageInterceptor` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:210 |
| `tenantBasedMessageRouter` | `MessageRouter` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:221 |
| `messageListenerBeanPostProcessor` | `MessageListenerBeanPostProcessor` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:266 |
| `queueServiceInfoContributor` | `ServiceInfoContributor` | QueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/configuration/QueueAutoConfiguration.java:275 |
| `socketQueueBridge` | `SocketQueueBridge` | SocketQueueAutoConfiguration | — | spring-support-dispatcher-starter/src/main/java/com/chua/starter/queue/socket/SocketQueueAutoConfiguration.java:41 |

共 **13** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
