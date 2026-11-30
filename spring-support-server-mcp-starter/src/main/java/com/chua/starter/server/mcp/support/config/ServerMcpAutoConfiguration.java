package com.chua.starter.server.mcp.support.config;

import com.chua.starter.mcp.support.config.McpAutoConfiguration;
import com.chua.starter.mcp.support.tool.McpToolContributor;
import com.chua.starter.server.mcp.support.tool.ServerNodeMcpTools;
import com.chua.starter.server.mcp.support.tool.SipMcpTools;
import com.chua.starter.server.support.service.ServerManageService;
import com.chua.starter.server.support.sip.SipServiceManager;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

import java.util.List;

/**
 * 服务器资产 MCP 工具自动配置。
 *
 * <p>只在 MCP 端点开启时注册工具贡献者；未开启时本模块不产生任何 Bean，
 * 也不影响 server 模块自身。</p>
 *
 * <p>业务服务用 {@link ObjectProvider} 延迟取用：自动配置解析期的
 * {@code @ConditionalOnBean} 看不到用户 {@code @Bean} 方法的定义，会把已存在
 * 的业务服务误判为缺失；延迟到工具清单收集时再判断，缺失则贡献空列表。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration(after = McpAutoConfiguration.class)
@ConditionalOnProperty(prefix = "plugin.mcp", name = "enabled", havingValue = "true")
public class ServerMcpAutoConfiguration {

    /**
     * 服务节点与 FRP 规则工具
     *
     * @param serverManageService 服务管理服务（缺失时不贡献工具）
     * @return 工具贡献者
     */
    @Bean
    public McpToolContributor serverNodeMcpTools(ObjectProvider<ServerManageService> serverManageService) {
        return () -> {
            ServerManageService service = serverManageService.getIfAvailable();
            return service == null ? List.of() : new ServerNodeMcpTools(service).contribute();
        };
    }

    /**
     * SIP 服务状态工具
     *
     * @param sipServiceManager SIP 中继服务管理器（缺失时不贡献工具）
     * @return 工具贡献者
     */
    @Bean
    public McpToolContributor sipMcpTools(ObjectProvider<SipServiceManager> sipServiceManager) {
        return () -> {
            SipServiceManager manager = sipServiceManager.getIfAvailable();
            return manager == null ? List.of() : new SipMcpTools(manager).contribute();
        };
    }
}
