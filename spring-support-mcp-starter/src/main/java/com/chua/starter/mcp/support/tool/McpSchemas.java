package com.chua.starter.mcp.support.tool;

import io.modelcontextprotocol.spec.McpSchema;

import java.util.List;
import java.util.Map;

/**
 * MCP 工具入参 JSON Schema 构造工具。
 *
 * <p>统一使用对象型 schema（{@code type=object}）：MCP 客户端按
 * {@code properties} 生成表单、按 {@code required} 做必填校验。这里只
 * 暴露拼装所需的最小原语，避免各贡献者手写 Map 结构出现字段名笔误。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public final class McpSchemas {

    /**
     * 工具方法类不允许实例化
     */
    private McpSchemas() {
    }

    /**
     * 构造对象型入参 schema
     *
     * @param properties 属性名到属性描述（如 {@code string("节点名称")}）的映射
     * @param required   必填属性名
     * @return 对象型 schema
     */
    public static McpSchema.JsonSchema object(Map<String, Object> properties, String... required) {
        Map<String, Object> safeProperties = properties == null ? Map.of() : Map.copyOf(properties);
        return new McpSchema.JsonSchema("object", safeProperties, List.of(required), Boolean.FALSE, null, null);
    }

    /**
     * 无参工具的空对象 schema
     *
     * @return 空对象型 schema
     */
    public static McpSchema.JsonSchema emptyObject() {
        return object(Map.of());
    }

    /**
     * 字符串属性
     *
     * @param description 属性说明
     * @return 属性描述
     */
    public static Map<String, Object> string(String description) {
        return Map.of("type", "string", "description", description);
    }

    /**
     * 整数属性
     *
     * @param description 属性说明
     * @return 属性描述
     */
    public static Map<String, Object> integer(String description) {
        return Map.of("type", "integer", "description", description);
    }

    /**
     * 布尔属性
     *
     * @param description 属性说明
     * @return 属性描述
     */
    public static Map<String, Object> bool(String description) {
        return Map.of("type", "boolean", "description", description);
    }
}
