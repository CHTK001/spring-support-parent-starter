package com.chua.starter.mcp.support.tool;

import java.util.List;

/**
 * MCP 工具贡献者。
 *
 * <p>业务 starter 实现本接口并注册为 Spring Bean，通用传输层在构建
 * {@code McpSyncServer} 时收集全部贡献者。未引入业务 starter 时端点仍可
 * 启动，只是工具列表为空。</p>
 *
 * <p>实现方只描述「工具定义 + 处理逻辑」，不关心传输、鉴权与端点路径。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@FunctionalInterface
public interface McpToolContributor {

    /**
     * 声明本模块提供的工具
     *
     * @return 工具定义列表，不能为 null
     */
    List<McpToolDefinition> contribute();
}
