package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.Agent;

import java.util.Collection;

/**
 * 原生 Agent 的声明式 MCP 配置契约。
 *
 * <p>宿主持久化 MCP 配置后由实现方按需装配到 Agent，能力层本身不感知数据库。</p>
 */
public interface AgentMcpConfigurer {

    /**
     * 为 Agent 装配声明式 MCP 能力。
     *
     * @param agent         目标 Agent
     * @param enabled       是否启用
     * @param onlyIds       仅连接的服务器标识，可为空
     * @param excludeIds    排除的服务器标识，可为空
     */
    void configureAgent(Agent agent, boolean enabled, Collection<String> onlyIds, Collection<String> excludeIds);
}
