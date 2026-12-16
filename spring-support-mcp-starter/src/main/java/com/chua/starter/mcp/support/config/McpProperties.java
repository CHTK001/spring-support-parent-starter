package com.chua.starter.mcp.support.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * MCP 服务端配置属性。
 *
 * <p>配置前缀：{@code plugin.mcp}。端点缺省开启（`plugin.mcp.enabled` 默认 `true`，显式
 * `false` 才关闭）；需要鉴权时再配 `auth-token`（非空才校验）。完整 YAML 配置示例：</p>
 *
 * <pre>
 * plugin:
 *   mcp:
 *     enabled: true                 # 是否暴露 MCP 端点（默认 true，显式 false 才关闭）
 *     endpoint: /mcp                # 端点路径，必须与客户端配置一致
 *     server-name: chua-mcp         # initialize 响应中的服务名
 *     server-version: 1.0.0         # initialize 响应中的服务版本
 *     auth-token: change-me         # 非空时要求 Bearer / X-MCP-Token 携带该令牌
 *     keep-alive-seconds: 30        # SSE 保活间隔，小于等于 0 表示关闭
 * </pre>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Data
@ConfigurationProperties(prefix = "plugin.mcp")
public class McpProperties {

    /**
     * 是否暴露 MCP 端点，默认开启（缺省 true；显式 false 才关闭）
     */
    private boolean enabled = true;

    /**
     * MCP 端点路径，默认 {@code /mcp}
     */
    private String endpoint = "/mcp";

    /**
     * initialize 响应中的服务名
     */
    private String serverName = "chua-mcp";

    /**
     * initialize 响应中的服务版本
     */
    private String serverVersion = "1.0.0";

    /**
     * 访问令牌：非空时要求请求携带 {@code Authorization: Bearer <token>}
     * 或 {@code X-MCP-Token: <token>}
     */
    private String authToken;

    /**
     * SSE 保活间隔（秒），小于等于 0 表示不开启保活
     */
    private long keepAliveSeconds = 30L;
}
