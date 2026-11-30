package com.chua.starter.mcp.support.tool;

import io.modelcontextprotocol.spec.McpSchema;

import java.util.Objects;

/**
 * MCP 工具定义。
 *
 * <p>业务 starter 通过 {@link McpToolContributor} 声明本记录，通用传输层负责
 * 转成 MCP SDK 的工具规格并挂到服务端。定义本身不含任何传输细节。</p>
 *
 * @param name        工具名（客户端唯一标识，建议 {@code 业务_动作} 形式）
 * @param title       展示标题
 * @param description 工具说明，直接影响模型是否选择该工具
 * @param inputSchema 入参 JSON Schema
 * @param kind        副作用类型，用于填充 annotations 提示
 * @param handler     执行逻辑
 * @author CH
 * @since 4.0.0.51
 */
public record McpToolDefinition(String name, String title, String description,
                                McpSchema.JsonSchema inputSchema, McpToolKind kind,
                                McpToolHandler handler) {

    /**
     * 紧凑构造器：校验必填项并归一缺省值
     */
    public McpToolDefinition {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("MCP 工具名不能为空");
        }
        description = description == null ? "" : description;
        inputSchema = inputSchema == null ? McpSchemas.emptyObject() : inputSchema;
        kind = kind == null ? McpToolKind.READ_ONLY : kind;
        Objects.requireNonNull(handler, "MCP 工具处理器不能为空");
    }

    /**
     * 创建只读工具
     *
     * @param name        工具名
     * @param title       展示标题
     * @param description 工具说明
     * @param inputSchema 入参 schema
     * @param handler     执行逻辑
     * @return 工具定义
     */
    public static McpToolDefinition readOnly(String name, String title, String description,
                                             McpSchema.JsonSchema inputSchema, McpToolHandler handler) {
        return new McpToolDefinition(name, title, description, inputSchema, McpToolKind.READ_ONLY, handler);
    }

    /**
     * 创建变更类工具（可逆）
     *
     * @param name        工具名
     * @param title       展示标题
     * @param description 工具说明
     * @param inputSchema 入参 schema
     * @param handler     执行逻辑
     * @return 工具定义
     */
    public static McpToolDefinition mutating(String name, String title, String description,
                                             McpSchema.JsonSchema inputSchema, McpToolHandler handler) {
        return new McpToolDefinition(name, title, description, inputSchema, McpToolKind.MUTATING, handler);
    }

    /**
     * 创建破坏性工具（不可回滚）
     *
     * @param name        工具名
     * @param title       展示标题
     * @param description 工具说明
     * @param inputSchema 入参 schema
     * @param handler     执行逻辑
     * @return 工具定义
     */
    public static McpToolDefinition destructive(String name, String title, String description,
                                                McpSchema.JsonSchema inputSchema, McpToolHandler handler) {
        return new McpToolDefinition(name, title, description, inputSchema, McpToolKind.DESTRUCTIVE, handler);
    }
}
