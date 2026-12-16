# spring-support-mcp-starter

MCP 服务端通用传输：进程内 streamable-HTTP 端点与工具契约。聚合 `McpToolContributor` 贡献的工具定义，挂到宿主 Servlet 容器；业务工具本身由独立 starter 提供，本模块只负责传输、注册与调用分发。

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-mcp-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

## 1. 架构与边界

- **装配入口**：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `McpAutoConfiguration`（`@AutoConfiguration`）。
- **双条件装配**：类级同时要求 `plugin.mcp.enabled=true` 且宿主为 Servlet Web 应用。任意一条不满足，四个 Bean（JSON 映射器、传输提供者、Servlet 注册、同步服务端）全部不装配，宿主零副作用。
- **传输实现**：MCP Java SDK 的 `HttpServletStreamableServerTransportProvider`（本身即 Servlet），经 `ServletRegistrationBean` 挂到宿主容器，端点名 `mcpStreamableHttp`，`asyncSupported=true`、`loadOnStartup=1`。库模块只声明 `spring-boot-autoconfigure` 与 SDK，不声明 `spring-boot-starter-web`（容器归宿主，见全局 R7）。
- **JSON 映射器必须显式构造**：`new JacksonMcpJsonMapper(JsonMapper.shared())`。SDK 默认走 `ServiceLoader` 找 `McpJsonMapperSupplier`，在 fat jar 嵌套结构下枚举不到，直接启动失败——不要改回默认发现。
- **工具契约归本模块，业务工具不归**：`McpToolContributor`（收集）/`McpToolDefinition`（单工具定义）/`McpSchemas`（schema 工具）在本模块；服务器资产等具体工具在 API 层模块实现并注册为贡献者 Bean 即可被收集（见 §4）。

```mermaid
flowchart LR
    contrib["业务 starter<br/>McpToolContributor Bean"] --> collect["collectDefinitions<br/>收集 + 校验重名"]
    collect --> spec["SyncToolSpecification 列表"]
    spec --> server["McpSyncServer（同步服务端）"]
    trans["HttpServletStreamableServerTransportProvider"] --> reg["ServletRegistrationBean<br/>端点 /mcp"]
    server --> trans
    client["MCP 客户端（Bearer/X-MCP-Token）"] --> reg
```

## 2. 配置（`plugin.mcp.*`）

配置类 `McpProperties`（`@ConfigurationProperties(prefix="plugin.mcp")`）：

| 配置项 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `plugin.mcp.enabled` | `boolean` | `true` | 总开关（缺省开启）；显式 `false` 才关闭，Servlet Web 宿主才装配 |
| `plugin.mcp.endpoint` | `String` | `/mcp` | streamable-HTTP 端点路径（空白回落 `/mcp`，必须与客户端配置一致） |
| `plugin.mcp.server-name` | `String` | `chua-mcp` | `initialize` 响应中的服务名 |
| `plugin.mcp.server-version` | `String` | `1.0.0` | `initialize` 响应中的服务版本 |
| `plugin.mcp.auth-token` | `String` | 无 | 非空时要求 `Authorization: Bearer <token>` 或 `X-MCP-Token: <token>`；校验由 SDK `ServerTransportSecurityValidator` 执行，失败返回 401 |
| `plugin.mcp.keep-alive-seconds` | `long` | `30` | SSE 保活间隔（秒）；`<=0` 表示不开启保活 |

```yaml
plugin:
  mcp:
    enabled: true                 # 缺省 true；仅显式 false 才关闭端点
    endpoint: /mcp                # 可省
    server-name: chua-mcp         # 可省
    server-version: 1.0.0         # 可省
    auth-token: ${MCP_TOKEN:}     # 建议从环境变量注入；空则不鉴权
    keep-alive-seconds: 30        # 可省；0 关闭保活
```

## 3. Bean 与端点

| Bean | 类型 | 说明 |
|---|---|---|
| `mcpJsonMapper` | `McpJsonMapper` | 显式 Jackson 映射器（`@ConditionalOnMissingBean`） |
| `mcpStreamableTransportProvider` | `HttpServletStreamableServerTransportProvider` | 传输提供者（`destroyMethod=""`，关闭归 `McpSyncServer`，避免双关） |
| `mcpServletRegistration` | `ServletRegistrationBean<...>` | 以 `endpoint` 挂到 Servlet 容器 |
| `mcpSyncServer` | `McpSyncServer`（`destroyMethod="closeGracefully"`） | 收集全部 `McpToolContributor` 定义后构建；工具重名在构建期直接抛 `IllegalStateException` 响亮失败 |

HTTP 面只有一个端点：`POST /mcp`（及同路径的 streamable-HTTP 协商/GET 流）。未开启或非 Servlet 宿主时该路径不存在（404）属预期。

## 4. 工具贡献（业务 starter 如何挂工具）

业务模块把工具声明为 `McpToolContributor` Bean，传输层在装配 `McpSyncServer` 时经 `ObjectProvider<McpToolContributor>` 泛型集合收集并逐项转 `SyncToolSpecification`：

- 工具名全局唯一：`collectDefinitions` 发现重名直接抛 `IllegalStateException`（含重名工具名），不要靠覆盖兜底；
- 结果序列化与错误转换由传输层统一处理：成功返回 `data`，失败抛带业务码异常转 `isError=true`，不要返回空壳成功信封冒充成功；
- 只读查询类工具应在定义上标 `readOnlyHint`、撤销类标 `destructiveHint`（见 `McpToolDefinition`），客户端据此做确认分级；
- 本模块没有默认工具：无贡献者时服务端照常构建、工具清单为空，行为等同“端点在、工具未挂”。

最小贡献形态（业务侧示意，签名以 `McpToolContributor`/`McpToolDefinition` 源码为准）：

```java
@Bean
public McpToolContributor serverTools(ServerManageService serverManageService) {
    return () -> List.of(
            McpToolDefinition.readOnly("server_node_list", "服务器节点列表", "列出服务器节点",
                    McpSchemas.emptyObject(), args -> serverManageService.listNodes())
            // 写操作用 mutating(...)，不可回滚操作用 destructive(...)，均需显式传 inputSchema 与 handler
    );
}
```

> 服务器资产工具的正式实现在 `spring-api-support-common-server-starter`（`com.chua.starter.server.mcp.support.*`），经 `ServerManageService`/`SipServiceManager` 消费业务契约；本模块不复制资产业务（R1/R2）。

## 5. 鉴权与运维口径

- `auth-token` 非空才装配安全校验器：请求必须带 `Authorization: Bearer <token>` 或 `X-MCP-Token: <token>`（令牌比较由 SDK 校验器按常量时间比较执行）；未带/错误返回 401 且不进入工具分发。
- `auth-token` 为空即不鉴权（与未升级节点兼容）；生产暴露端点时务必配置令牌并走环境变量/配置中心，不要把明文写进仓库。
- 端点缺省开启：引入本模块即挂端点；不需要时显式 `plugin.mcp.enabled=false`。`/mcp` 需同时进宿主 OAuth/网关白名单口径核对（本模块不自建用户体系，鉴权只认这枚令牌）。
- SSE 保活由 `keep-alive-seconds` 控制（缺省 30s）；长连接被网关空闲超时掐断时调小或配合网关保活，不要改代码硬编码。

## 6. 能力矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| 配置开关（共 1 处 ConditionalOnProperty，双条件） | 支持 | `plugin.mcp.enabled`（`McpAutoConfiguration` 类级，`havingValue="true"` + `matchIfMissing=true` + Servlet Web，缺省开启，详见模块 README 开关表） |
| HTTP 端点 | 支持 | `${plugin.mcp.endpoint:/mcp}`（`McpAutoConfiguration#mcpServletRegistration`，`ServletRegistrationBean`） |
| 工具贡献契约 | 支持 | `McpToolContributor`/`McpToolDefinition`/`McpSchemas` + `collectDefinitions` 重名响亮失败（见 §4） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 `@Spi` 注解（见 §3）；工具发现走 Spring `ObjectProvider<McpToolContributor>`，非 ServiceProvider 索引 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| `plugin.mcp.enabled` | `@ConditionalOnProperty(prefix="plugin.mcp", name="enabled", havingValue="true", matchIfMissing=true)` + `@ConditionalOnWebApplication(SERVLET)`（`McpAutoConfiguration` 类级） | 开启（缺省 `true`，无配置也挂端点；显式 `false` 才关闭） |

## SPI

| SPI 接口 | 别名 | 实现类 | 状态 |
| --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | 未实测 |

模块级上下文见 [docs/MODULE.md](docs/MODULE.md)。
