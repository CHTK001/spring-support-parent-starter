package com.chua.starter.mcp.support.config;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityException;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityValidator;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import com.chua.starter.mcp.support.tool.McpToolArguments;
import com.chua.starter.mcp.support.tool.McpToolContributor;
import com.chua.starter.mcp.support.tool.McpToolDefinition;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * MCP 服务端自动配置。
 *
 * <p>把 MCP SDK 的 streamable-HTTP 传输注册成宿主的 Servlet，用它驱动一个
 * 进程内 {@link McpSyncServer}；不另起进程、不内置 Web 容器，端点是否可达
 * 取决于宿主的 Tomcat/Jetty 等容器。缺省开启（{@code matchIfMissing=true}）；
 * 需要时用 {@code plugin.mcp.enabled=false} 关闭。</p>
 *
 * <p>工具由 {@link McpToolContributor} 提供：本模块只做「收集定义 → 转成
 * SDK 规格 → 调用处理器 → 序列化结果」，不实现任何具体业务。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration
@EnableConfigurationProperties(McpProperties.class)
@ConditionalOnProperty(prefix = "plugin.mcp", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@Slf4j
public class McpAutoConfiguration {

    /**
     * Bearer 令牌前缀
     */
    private static final String BEARER_PREFIX = "Bearer ";

    /**
     * 备用令牌请求头
     */
    private static final String TOKEN_HEADER = "X-MCP-Token";

    /**
     * MCP 的 JSON 映射器。
     *
     * <p>必须显式构造：SDK 默认走 {@code ServiceLoader} 发现实现，在 Spring Boot
     * fat jar 的嵌套 jar 结构下枚举不到 {@code McpJsonMapperSupplier}，会直接
     * 启动失败。</p>
     *
     * @return JSON 映射器
     */
    @Bean
    @ConditionalOnMissingBean
    public McpJsonMapper mcpJsonMapper() {
        return new JacksonMcpJsonMapper(JsonMapper.shared());
    }

    /**
     * streamable-HTTP 传输提供者（同时是一个 Servlet）。
     *
     * <p>关闭由 {@link McpSyncServer} 负责，这里禁用 Spring 的销毁推断，
     * 避免关闭流程执行两次。</p>
     *
     * @param properties 配置属性
     * @param jsonMapper JSON 映射器
     * @return 传输提供者
     */
    @Bean(destroyMethod = "")
    @ConditionalOnMissingBean
    public HttpServletStreamableServerTransportProvider mcpStreamableTransportProvider(
            McpProperties properties, McpJsonMapper jsonMapper) {
        HttpServletStreamableServerTransportProvider.Builder builder =
                HttpServletStreamableServerTransportProvider.builder()
                        .jsonMapper(jsonMapper)
                        .mcpEndpoint(normalizeEndpoint(properties.getEndpoint()));
        if (properties.getKeepAliveSeconds() > 0) {
            builder.keepAliveInterval(Duration.ofSeconds(properties.getKeepAliveSeconds()));
        }
        String authToken = properties.getAuthToken();
        if (authToken != null && !authToken.isBlank()) {
            builder.securityValidator(bearerTokenValidator(authToken.trim()));
        }
        return builder.build();
    }

    /**
     * 把传输提供者挂到宿主 Servlet 容器。
     *
     * @param transportProvider 传输提供者
     * @param properties        配置属性
     * @return Servlet 注册
     */
    @Bean
    @ConditionalOnMissingBean
    public ServletRegistrationBean<HttpServletStreamableServerTransportProvider> mcpServletRegistration(
            HttpServletStreamableServerTransportProvider transportProvider, McpProperties properties) {
        String endpoint = normalizeEndpoint(properties.getEndpoint());
        ServletRegistrationBean<HttpServletStreamableServerTransportProvider> registration =
                new ServletRegistrationBean<>(transportProvider, endpoint);
        registration.setName("mcpStreamableHttp");
        registration.setAsyncSupported(true);
        registration.setLoadOnStartup(1);
        return registration;
    }

    /**
     * 同步 MCP 服务端：收集全部工具贡献者并挂载。
     *
     * @param transportProvider 传输提供者
     * @param jsonMapper        JSON 映射器
     * @param contributors      工具贡献者
     * @param properties        配置属性
     * @return 同步 MCP 服务端
     */
    @Bean(destroyMethod = "closeGracefully")
    @ConditionalOnMissingBean
    public McpSyncServer mcpSyncServer(HttpServletStreamableServerTransportProvider transportProvider,
                                       McpJsonMapper jsonMapper,
                                       ObjectProvider<McpToolContributor> contributors,
                                       McpProperties properties) {
        List<McpToolDefinition> definitions = collectDefinitions(contributors);
        List<McpServerFeatures.SyncToolSpecification> specifications = new ArrayList<>(definitions.size());
        for (McpToolDefinition definition : definitions) {
            specifications.add(toSpecification(definition, jsonMapper));
        }
        McpSyncServer server = McpServer.sync(transportProvider)
                .serverInfo(properties.getServerName(), properties.getServerVersion())
                .jsonMapper(jsonMapper)
                .tools(specifications)
                .build();
        log.info("[MCP] streamable-HTTP 端点已启用: {}，工具 {} 个，鉴权: {}",
                normalizeEndpoint(properties.getEndpoint()), definitions.size(),
                properties.getAuthToken() == null || properties.getAuthToken().isBlank() ? "关闭" : "Bearer 令牌");
        return server;
    }

    /**
     * 汇总全部贡献者的工具定义并校验重名
     *
     * @param contributors 贡献者
     * @return 工具定义列表
     */
    private static List<McpToolDefinition> collectDefinitions(ObjectProvider<McpToolContributor> contributors) {
        List<McpToolDefinition> definitions = new ArrayList<>();
        Set<String> names = new HashSet<>();
        contributors.orderedStream().forEach(contributor -> {
            List<McpToolDefinition> contributed = contributor.contribute();
            if (contributed == null) {
                return;
            }
            for (McpToolDefinition definition : contributed) {
                if (!names.add(definition.name())) {
                    throw new IllegalStateException("MCP 工具重名: " + definition.name());
                }
                definitions.add(definition);
            }
        });
        return definitions;
    }

    /**
     * 把工具定义转成 SDK 的同步工具规格
     *
     * @param definition 工具定义
     * @param jsonMapper JSON 映射器
     * @return SDK 工具规格
     */
    private static McpServerFeatures.SyncToolSpecification toSpecification(McpToolDefinition definition,
                                                                          McpJsonMapper jsonMapper) {
        McpSchema.Tool tool = McpSchema.Tool.builder()
                .name(definition.name())
                .title(definition.title())
                .description(definition.description())
                .inputSchema(definition.inputSchema())
                .annotations(new McpSchema.ToolAnnotations(definition.title(),
                        definition.kind().isReadOnly(), definition.kind().isDestructive(),
                        null, null, null))
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> invoke(definition, request, jsonMapper))
                .build();
    }

    /**
     * 执行工具并把返回值转成 MCP 结果
     *
     * @param definition 工具定义
     * @param request    调用请求
     * @param jsonMapper JSON 映射器
     * @return 工具结果
     */
    private static McpSchema.CallToolResult invoke(McpToolDefinition definition, McpSchema.CallToolRequest request,
                                                   McpJsonMapper jsonMapper) {
        try {
            Object result = definition.handler().invoke(new McpToolArguments(request.arguments()));
            if (result instanceof McpSchema.CallToolResult callToolResult) {
                return callToolResult;
            }
            String text = result instanceof String string ? string : jsonMapper.writeValueAsString(result);
            return McpSchema.CallToolResult.builder().addTextContent(text).isError(false).build();
        } catch (Exception e) {
            log.warn("[MCP] 工具 {} 执行失败: {}", definition.name(), e.getMessage(), e);
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return McpSchema.CallToolResult.builder()
                    .addTextContent("工具执行失败: " + message)
                    .isError(true)
                    .build();
        }
    }

    /**
     * 构造 Bearer 令牌校验器
     *
     * @param token 期望的令牌
     * @return 校验器
     */
    private static ServerTransportSecurityValidator bearerTokenValidator(String token) {
        byte[] expected = token.getBytes(StandardCharsets.UTF_8);
        return headers -> {
            String presented = firstHeader(headers, "Authorization");
            if (presented != null && presented.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
                presented = presented.substring(BEARER_PREFIX.length()).trim();
            } else {
                presented = firstHeader(headers, TOKEN_HEADER);
            }
            if (presented == null
                    || !MessageDigest.isEqual(expected, presented.trim().getBytes(StandardCharsets.UTF_8))) {
                throw new ServerTransportSecurityException(HttpServletResponse.SC_UNAUTHORIZED,
                        "未授权：MCP 访问令牌缺失或不匹配");
            }
        };
    }

    /**
     * 大小写不敏感地读取首个请求头
     *
     * @param headers 请求头
     * @param name    头名
     * @return 头值，缺失返回 null
     */
    private static String firstHeader(Map<String, List<String>> headers, String name) {
        if (headers == null || headers.isEmpty()) {
            return null;
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(name)) {
                List<String> values = entry.getValue();
                return values == null || values.isEmpty() ? null : values.get(0);
            }
        }
        return null;
    }

    /**
     * 端点路径归一：确保以 / 开头、去掉尾部斜杠
     *
     * @param endpoint 原始配置
     * @return 归一后的路径
     */
    private static String normalizeEndpoint(String endpoint) {
        String value = endpoint == null || endpoint.isBlank() ? "/mcp" : endpoint.trim();
        if (!value.startsWith("/")) {
            value = "/" + value;
        }
        while (value.length() > 1 && value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }
}
