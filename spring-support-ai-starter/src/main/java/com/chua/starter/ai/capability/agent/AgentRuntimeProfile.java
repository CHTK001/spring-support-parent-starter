package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.AgentMode;
import com.chua.common.support.utils.CollectionUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 单个 managed Agent 的运行时配置不可变快照。
 *
 * <p>配置中心为每条 managed 记录分别保存 MCP 工具、子代理委派、
 * 默认技能、记忆体、规划、工具循环轮数与 Token 预算。</p>
 *
 * @param agentName         运行时 Agent 唯一名称（可为空，表示未配置）
 * @param mcp               MCP 工具基线开关
 * @param mcpServers        MCP 服务器 ID 清单；null 表示继承，空列表表示禁用
 * @param subAgent          子代理委派基线开关
 * @param defaultSkills     默认技能名清单；null 表示继承，空列表表示不注入
 * @param memory            是否启用记忆体
 * @param planning          是否允许规划能力
 * @param maxToolIterations 工具调用循环轮数上限，0 表示沿用运行时默认
 * @param maxTotalTokens    Agent 累计 Token 预算上限，0 表示不设预算
 * @param execution         独立引擎、决策、重试及压缩配置
 * @author CH
 * @since 4.0.0.71
 */
public record AgentRuntimeProfile(
        String agentName,
        CapabilitySwitch mcp,
        List<String> mcpServers,
        CapabilitySwitch subAgent,
        List<String> defaultSkills,
        boolean memory,
        boolean planning,
        int maxToolIterations,
        long maxTotalTokens,
        AgentExecutionSettings execution) {

    public AgentRuntimeProfile(String agentName, CapabilitySwitch mcp, List<String> mcpServers,
                               CapabilitySwitch subAgent, List<String> defaultSkills, boolean memory,
                               boolean planning, int maxToolIterations, long maxTotalTokens) {
        this(agentName, mcp, mcpServers, subAgent, defaultSkills, memory, planning,
                maxToolIterations, maxTotalTokens, AgentExecutionSettings.DEFAULT);
    }

    public static final AgentRuntimeProfile DEFAULT = new AgentRuntimeProfile(
            null, CapabilitySwitch.INHERIT, null, CapabilitySwitch.INHERIT, null,
            true, false, 0, 0L);

    public AgentRuntimeProfile {
        agentName = agentName == null || agentName.isBlank() ? null : agentName.trim();
        mcp = mcp == null ? CapabilitySwitch.INHERIT : mcp;
        subAgent = subAgent == null ? CapabilitySwitch.INHERIT : subAgent;
        mcpServers = mcpServers == null ? null : List.copyOf(mcpServers);
        defaultSkills = defaultSkills == null ? null : List.copyOf(defaultSkills);
        execution = execution == null ? AgentExecutionSettings.DEFAULT : execution;
        if (maxToolIterations < 0 || maxTotalTokens < 0L) {
            throw new IllegalArgumentException("执行边界必须为非负整数");
        }
    }

    public AgentRuntimeProfile withAgentName(String newAgentName) {
        return new AgentRuntimeProfile(newAgentName, mcp, mcpServers, subAgent, defaultSkills,
                memory, planning, maxToolIterations, maxTotalTokens, execution);
    }

    public AgentRuntimeProfile withMaxTotalTokens(long tokenBudget) {
        return new AgentRuntimeProfile(agentName, mcp, mcpServers, subAgent, defaultSkills,
                memory, planning, maxToolIterations, tokenBudget, execution);
    }

    public enum CapabilitySwitch {
        INHERIT,
        ON,
        OFF;

        public static CapabilitySwitch parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return INHERIT;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "on", "true", "1", "yes" -> ON;
                case "off", "false", "0", "no" -> OFF;
                default -> INHERIT;
            };
        }
    }

    public static boolean resolve(CapabilitySwitch platformSwitch,
                                  boolean roleConfigured, boolean roleEnabled) {
        if (platformSwitch == CapabilitySwitch.OFF) {
            return false;
        }
        if (roleConfigured) {
            return roleEnabled;
        }
        return platformSwitch == CapabilitySwitch.ON;
    }

    public boolean requiresAgent() {
        return requiresAgent(true);
    }

    public boolean requiresAgent(boolean toolsAllowed) {
        boolean capability = toolsAllowed
                && (mcp == CapabilitySwitch.ON
                || subAgent == CapabilitySwitch.ON
                || planning
                || CollectionUtils.isNotEmpty(defaultSkills));
        return agentName != null || !memory || capability || maxToolIterations > 0 || maxTotalTokens > 0L
                || execution.runtimeProvider() != null || execution.decision().config().enabled()
                || execution.compression().enabled() || execution.retry().maxRetries() > 0
                || !execution.shellTool() || execution.planMaxTask() > 0 || execution.mode() != null;
    }

    public Set<String> requiredFeatures(AgentMode effectiveMode, boolean mcpEnabled) {
        Set<String> needed = new LinkedHashSet<>(execution.requiredFeatures(effectiveMode).keySet());
        if (mcpEnabled) {
            needed.add("mcp");
        }
        if (CollectionUtils.isNotEmpty(defaultSkills)) {
            needed.add("skills");
        }
        if (planning) {
            needed.add("planning");
        }
        if (!memory) {
            needed.add("memory");
        }
        if (maxToolIterations > 0) {
            needed.add("tool-iterations");
        }
        if (maxTotalTokens > 0L) {
            needed.add("budget");
        }
        return needed;
    }
}
