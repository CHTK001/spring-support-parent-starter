package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.Agent;

import java.util.Collection;

/**
 * 原生 Agent 的声明式技能配置契约。
 */
public interface AgentSkillConfigurer {

    /**
     * 为 Agent 装配已安装技能。
     *
     * @param agent 目标 Agent
     * @param names 选择的技能名，可为空
     */
    void configureAgent(Agent agent, Collection<String> names);

    /**
     * 注册技能目录失效回调。
     *
     * @param listener 回调，可为空
     */
    void setInvalidationListener(Runnable listener);
}
