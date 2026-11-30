package com.chua.starter.ai.support.configuration.agent;

import com.chua.common.support.ai.agent.Agent;
import com.chua.common.support.ai.agent.AgentApprovalGate;
import com.chua.common.support.ai.agent.AgentBudget;
import com.chua.common.support.ai.agent.AgentDefinition;
import com.chua.common.support.ai.agent.AgentMode;
import com.chua.common.support.ai.chat.ChatClient;
import com.chua.starter.ai.support.chat.AgentChatClient;
import com.chua.starter.ai.support.chat.ChatSkillSupport;
import com.chua.starter.ai.support.chat.ModelClientResolver;
import com.chua.starter.ai.support.configuration.runtime.AgentProviderFactory;
import com.chua.starter.ai.support.manage.api.AgentMcpRuntimeService;
import com.chua.starter.ai.support.manage.store.SysAiAgent;
import com.chua.starter.ai.support.workspace.WorkspacePathResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 为独立调用、编排步骤及跨引擎委派创建完整子 Agent，避免退回裸模型调用。
 * @author CH
 */
@Service
@RequiredArgsConstructor
public class ManagedAgentRuntimeFactory {
    /** 运行时 SPI 选择。 */
    private final AgentProviderFactory providers;
    /** 当前渠道模型供给。 */
    private final ModelClientResolver models;
    /** 通用执行配置。 */
    private final AgentExecutionConfigurer execution;
    /** 平台安全门。 */
    private final AgentApprovalGate approval;
    /** 技能装配。 */
    private final ChatSkillSupport skills;
    /** MCP 私有连接。 */
    private final AgentMcpRuntimeService mcp;
    /** 稳定且受约束的工作目录。 */
    private final WorkspacePathResolver workspaces;

    /**
     * 创建由调用方关闭的独立叶子实例，使用自己的模型与全部执行配置。
     * @param record 已授权的子 Agent 记录
     * @return 拥有运行时及客户端资源的包装器
     */
    public AgentChatClient createLeaf(SysAiAgent record) {
        if (!Boolean.TRUE.equals(record.getEnabled())) throw new IllegalArgumentException("子 Agent 已停用");
        AgentRuntimeProfile profile = AgentRuntimeProfile.fromManaged(record);
        if (profile.execution().mode() != null && profile.execution().mode() != AgentMode.SINGLE) {
            throw new IllegalArgumentException("独立子 Agent 只支持 SINGLE 模式");
        }
        Agent agent = providers.createAgent(profile.execution().runtimeProvider());
        List<AutoCloseable> resources = new ArrayList<>();
        try {
            boolean mcpEnabled = AgentRuntimeProfile.resolve(profile.mcp(), false, false);
            if (record.getProviderId() == null || record.getModel() == null) {
                throw new IllegalArgumentException("子 Agent 缺少渠道或模型");
            }
            ChatClient client = models.resolveFresh(record.getProviderId() + ":" + record.getModel());
            if (client == null) throw new IllegalArgumentException("子 Agent 渠道或模型当前不可用");
            resources.add(client);
            AgentDefinition.Builder definition = AgentDefinition.builder().id(record.getAgentId())
                    .name(record.getName()).description(record.getDescription()).role(record.getRole())
                    .instruction(record.getInstruction()).leader(false).memory(profile.memory())
                    .planning(profile.planning()).mcp(mcpEnabled);
            if (record.getSystemPrompt() != null && !record.getSystemPrompt().isBlank()) {
                definition.systemPrompt(record.getSystemPrompt());
            }
            if (profile.maxToolIterations() > 0) definition.maxToolIterations(profile.maxToolIterations());
            agent.definition(definition.build()).chatClient(AgentChatClient.borrowedClient(client))
                    .mode(AgentMode.SINGLE).sessionId("invoke-" + UUID.randomUUID())
                    .workspace(workspaces.managedAgentWorkspace(record.getAgentId()).toString());
            if (agent.supportedFeatures().contains("decision-risk")) agent.riskAdjudicator(approval);
            var decisions = execution.configure(agent, profile, AgentMode.SINGLE);
            if (decisions != null) resources.add(decisions);
            if (profile.maxToolIterations() > 0) agent.maxToolIterations(profile.maxToolIterations());
            if (profile.maxTotalTokens() > 0) {
                agent.budget(new AgentBudget(profile.maxTotalTokens(), 0L, 0L, 0L, 0L, 0L));
            }
            if (profile.planning()) agent.plan(true);
            if (agent.supportedFeatures().contains("skills")) {
                skills.configureAgent(agent, profile.defaultSkills());
            } else if (profile.defaultSkills() != null && !profile.defaultSkills().isEmpty()) {
                throw new IllegalArgumentException("所选子 Agent 运行时不支持平台技能");
            }
            if (mcpEnabled && !agent.supportedFeatures().contains("mcp")) {
                throw new IllegalArgumentException("所选子 Agent 运行时不支持平台 MCP 接入");
            }
            agent.mcp(mcpEnabled);
            var connections = mcp.configure(agent, mcpEnabled, profile.mcpServers(), null);
            if (connections != null) resources.add(connections::close);
            return new AgentChatClient(agent).withAgentClose().withCloseHook(() -> closeResources(resources));
        } catch (RuntimeException | Error failure) {
            try { agent.close(); }
            catch (RuntimeException | Error closeFailure) { failure.addSuppressed(closeFailure); }
            try { closeResources(resources); }
            catch (RuntimeException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    /** @param resources 本轮私有资源，按逆序释放 */
    private static void closeResources(List<AutoCloseable> resources) {
        IllegalStateException failure = null;
        for (int index = resources.size() - 1; index >= 0; index--) {
            try { resources.get(index).close(); }
            catch (Exception closeFailure) {
                if (failure == null) failure = new IllegalStateException("释放 Agent 私有资源失败");
                failure.addSuppressed(closeFailure);
            }
        }
        if (failure != null) throw failure;
    }
}
