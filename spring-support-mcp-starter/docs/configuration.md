# spring-support-mcp-starter · 配置项

> 从 `@ConfigurationProperties` 自动抽取（2026-12-18）。无该注解时本模块没有可绑定配置，行为由代码常量或上游 starter 决定。

## `plugin.mcp`（McpProperties，spring-support-mcp-starter/src/main/java/com/chua/starter/mcp/support/config/McpProperties.java）

| 字段 | 类型 | 默认值 |
| --- | --- | --- |
| `enabled` | `boolean` | `true` |
| `endpoint` | `String` | `"/mcp"` |
| `serverName` | `String` | `"chua-mcp"` |
| `serverVersion` | `String` | `"1.0.0"` |
| `authToken` | `String` | — |
| `keepAliveSeconds` | `long` | `30L` |

```yaml
plugin.mcp:
  enabled: true
  endpoint: "/mcp"
  serverName: "chua-mcp"
  serverVersion: "1.0.0"
  authToken: <<值>>
  keepAliveSeconds: 30L
```
