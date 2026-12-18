# spring-support-mcp-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 1 | `spring-support-mcp-starter/src/main/java/com/chua/starter/mcp/support/config/McpProperties.java:27` |
| `@AutoConfiguration` | 1 | `spring-support-mcp-starter/src/main/java/com/chua/starter/mcp/support/config/McpAutoConfiguration.java:50` |
| `@ConditionalOnProperty` | 1 | `spring-support-mcp-starter/src/main/java/com/chua/starter/mcp/support/config/McpAutoConfiguration.java:52` |
| `@ConditionalOnMissingBean` | 4 | `spring-support-mcp-starter/src/main/java/com/chua/starter/mcp/support/config/McpAutoConfiguration.java:77` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
