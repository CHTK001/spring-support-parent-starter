# spring-support-mcp-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `mcpJsonMapper` | `McpJsonMapper` | McpAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-mcp-starter/src/main/java/com/chua/starter/mcp/support/config/McpAutoConfiguration.java:76 |
| `mcpStreamableTransportProvider` | `HttpServletStreamableServerTransportProvider` | McpAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-mcp-starter/src/main/java/com/chua/starter/mcp/support/config/McpAutoConfiguration.java:92 |
| `mcpServletRegistration` | `ServletRegistrationBean<HttpServletStreamableServerTransportProvider>` | McpAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-mcp-starter/src/main/java/com/chua/starter/mcp/support/config/McpAutoConfiguration.java:117 |
| `mcpSyncServer` | `McpSyncServer` | McpAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-mcp-starter/src/main/java/com/chua/starter/mcp/support/config/McpAutoConfiguration.java:139 |

共 **4** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
