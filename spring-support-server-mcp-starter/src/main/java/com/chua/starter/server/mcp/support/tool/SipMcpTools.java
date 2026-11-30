package com.chua.starter.server.mcp.support.tool;

import com.chua.starter.mcp.support.tool.McpSchemas;
import com.chua.starter.mcp.support.tool.McpToolContributor;
import com.chua.starter.mcp.support.tool.McpToolDefinition;
import com.chua.starter.server.support.sip.SipServiceManager;

import java.util.List;
import java.util.Map;

/**
 * SIP 中继服务的 MCP 工具。
 *
 * <p>只读暴露 {@link SipServiceManager} 的运行状态与已注册 Provider 快照，
 * 不提供启停入口：中继的启停由系统配置与运维流程控制。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class SipMcpTools implements McpToolContributor {

    /**
     * SIP 中继服务管理器
     */
    private final SipServiceManager sipServiceManager;

    /**
     * 构造 SIP 工具集
     *
     * @param sipServiceManager SIP 中继服务管理器
     */
    public SipMcpTools(SipServiceManager sipServiceManager) {
        this.sipServiceManager = sipServiceManager;
    }

    /**
     * 声明 SIP 状态工具
     *
     * @return 工具定义列表
     */
    @Override
    public List<McpToolDefinition> contribute() {
        return List.of(status());
    }

    /**
     * SIP 服务与隧道状态
     *
     * @return 工具定义
     */
    private McpToolDefinition status() {
        return McpToolDefinition.readOnly("sip_service_status", "SIP 服务与隧道状态",
                "查询内嵌 SIP 中继的运行状态：监听端口、已注册 Provider 及其声明的服务、等待桥接的隧道数量。",
                McpSchemas.emptyObject(),
                arguments -> new SipStatus(sipServiceManager.isRunning(),
                        sipServiceManager.getControlPort(),
                        sipServiceManager.getProviderCount(),
                        sipServiceManager.getPendingTunnelCount(),
                        sipServiceManager.getProviderServices()));
    }

    /**
     * SIP 运行状态快照
     *
     * @param running             是否运行中
     * @param controlPort         控制端口，未运行为 0
     * @param providerCount       已注册 Provider 数量
     * @param pendingTunnelCount  等待桥接的隧道数量
     * @param providers           Provider 标识到服务声明的映射
     */
    public record SipStatus(boolean running, int controlPort, int providerCount,
                            int pendingTunnelCount, Map<String, String> providers) {
    }
}
