# spring-support-mcp-starter

MCP 服务端通用传输：streamable-HTTP 端点与工具契约（默认关闭，`plugin.mcp.enabled=false`）。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-mcp-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```
## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | `plugin.mcp.enabled`（`McpAutoConfiguration` 类级，`havingValue="true"` 无 matchIfMissing + Servlet Web 双条件，详见模块 README 开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `plugin.mcp.enabled` | `@ConditionalOnProperty(prefix="plugin.mcp", name="enabled", havingValue="true")` + `@ConditionalOnWebApplication(SERVLET)`（`McpAutoConfiguration` 类级，无 matchIfMissing） | 关闭（缺省 `false`，无 MCP 端点） |

## SPI

| SPI 接口 | 别名 | 实现类 | 状态 |
| --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | 未实测 |

模块级上下文见 [docs/MODULE.md](docs/MODULE.md)。

