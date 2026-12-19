# spring-support-ai-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `chatClientRegistry` | `ChatClientRegistry` | AiCapabilityAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-ai-starter/src/main/java/com/chua/starter/ai/capability/config/AiCapabilityAutoConfiguration.java:52 |
| `yamlChatClient` | `ChatClient` | AiCapabilityAutoConfiguration | `@ConditionalOnProperty(prefix = "plugin.ai.chat", name = "enabled", havingValue = "true")`<br>`@ConditionalOnExpression("'${plugin.ai.chat.app-key:}'.trim().length() > 0")` | spring-support-ai-starter/src/main/java/com/chua/starter/ai/capability/config/AiCapabilityAutoConfiguration.java:72 |
| `defaultChatClient` | `ChatClient` | AiCapabilityAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-ai-starter/src/main/java/com/chua/starter/ai/capability/config/AiCapabilityAutoConfiguration.java:115 |

共 **3** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
