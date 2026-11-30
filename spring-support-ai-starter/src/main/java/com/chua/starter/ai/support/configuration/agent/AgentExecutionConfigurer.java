package com.chua.starter.ai.support.configuration.agent;

import com.chua.common.support.ai.agent.Agent;
import com.chua.common.support.ai.agent.AgentMode;
import com.chua.common.support.ai.chat.DecisionsClient;
import com.chua.starter.ai.support.chat.DecisionClientRegistry;
import com.chua.starter.ai.support.util.AiUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 托管实例与会话实例共用的执行配置装配器。
 * @author CH
 */
@Service
@RequiredArgsConstructor
public class AgentExecutionConfigurer {
    /** 决策客户端由渠道契约创建。 */
    private final DecisionClientRegistry decisions;

    /**
     * 校验实际运行时并应用完整配置；客户端归调用方资源生命周期管理。
     * @param agent 已创建引擎
     * @param profile 当前 Agent 配置
     * @param mode 最终编排模式
     * @return 本次独立决策客户端，未启用时为 null
     */
    public DecisionsClient configure(Agent agent, AgentRuntimeProfile profile, AgentMode mode) {
        AgentExecutionSettings settings = profile.execution();
        settings.validateCapabilities(agent, mode);
        if (com.chua.common.support.ai.agent.AgentTaskOrchestrator.supports(mode)) {
            if (profile.planning() || settings.planMaxTask() > 0 || settings.decision().config().enabled()
                    || settings.retry().maxRetries() > 0 || settings.compression().enabled()) {
                throw new IllegalArgumentException("PIPELINE/FAN_OUT 的决策、重试、压缩与规划请在对应子 Agent 配置");
            }
            agent.executionContext(() -> {
                var user = AiUserContext.currentUser();
                ClassLoader loader = Thread.currentThread().getContextClassLoader();
                return task -> () -> {
                    ClassLoader previous = Thread.currentThread().getContextClassLoader();
                    try {
                        Thread.currentThread().setContextClassLoader(loader);
                        AiUserContext.runWith(user, task);
                    } finally {
                        Thread.currentThread().setContextClassLoader(previous);
                    }
                };
            });
        }
        if (!profile.memory() && !agent.supportedFeatures().contains("memory")) {
            throw new IllegalArgumentException("所选 Agent 运行时不支持关闭原生会话记忆");
        }
        if (agent.supportedFeatures().contains("native-read-only") && profile.maxToolIterations() > 0) {
            throw new IllegalArgumentException("所选只读 CLI 运行时不支持平台工具轮数配置");
        }
        if (profile.planning() && !agent.supportedFeatures().contains("planning")) {
            throw new IllegalArgumentException("所选 Agent 运行时不支持平台规划工具");
        }
        if (profile.maxTotalTokens() > 0 && !agent.supportedFeatures().contains("budget")) {
            throw new IllegalArgumentException("所选 Agent 运行时不支持 Token 预算熔断");
        }
        DecisionsClient client = null;
        try {
            if (settings.decision().config().enabled()) {
                client = decisions.client(settings.decision().providerId(), settings.decision().model());
                if (client == null) throw new IllegalArgumentException("所选决策渠道或模型当前不可用");
                agent.decisionsClient(client);
            }
            settings.apply(agent);
            return client;
        } catch (RuntimeException | Error failure) {
            if (client != null) {
                try { client.close(); }
                catch (RuntimeException | Error closeFailure) { failure.addSuppressed(closeFailure); }
            }
            throw failure;
        }
    }
}
