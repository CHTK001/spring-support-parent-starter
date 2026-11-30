package com.chua.starter.mcp.support.tool;

/**
 * MCP 工具处理器。
 *
 * <p>参数已由框架解析为 {@link McpToolArguments}；返回值支持三种形态：</p>
 * <ul>
 *   <li>字符串 —— 直接作为文本内容返回</li>
 *   <li>{@code McpSchema.CallToolResult} —— 原样返回，用于自定义错误与结构化内容</li>
 *   <li>其它对象 —— 由 MCP JSON 映射器序列化为 JSON 文本</li>
 * </ul>
 *
 * <p>抛出异常时框架返回 {@code isError=true} 的文本结果，消息带异常说明。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@FunctionalInterface
public interface McpToolHandler {

    /**
     * 执行工具逻辑
     *
     * @param arguments 调用参数
     * @return 文本、结构化结果或 {@code CallToolResult}
     * @throws Exception 业务异常，由框架转成错误结果
     */
    Object invoke(McpToolArguments arguments) throws Exception;
}
