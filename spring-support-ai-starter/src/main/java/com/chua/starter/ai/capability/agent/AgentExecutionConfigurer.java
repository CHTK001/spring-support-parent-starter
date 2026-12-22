package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.Agent;
import com.chua.common.support.ai.agent.AgentDecisionConfig;
import com.chua.common.support.ai.agent.AgentMode;
import com.chua.common.support.ai.agent.AgentRiskDecision;
import com.chua.common.support.ai.agent.AgentRiskAdjudicator;
import com.chua.common.support.ai.agent.AgentRiskRequest;
import com.chua.common.support.ai.agent.DecisionsAgentRiskAdjudicator;
import com.chua.common.support.ai.agent.ToolRiskPolicy;
import com.chua.common.support.ai.chat.DecisionsClient;
import com.chua.starter.ai.capability.chat.DecisionClientResolver;
import com.chua.starter.ai.capability.setting.UserContextRunner;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 托管实例与会话实例共用的执行配置装配器。
 * @author CH
 */
public class AgentExecutionConfigurer {
    /** 决策客户端由渠道契约创建。 */
    private final DecisionClientResolver decisions;

    /** Application-owned native process retention; absent in standalone assembly. */
    private final AgentRuntimeResourceRegistry runtimeResources;

    /** 用户上下文执行器（组合式执行线程携带用户身份与类加载器）。 */
    private final UserContextRunner userContextRunner;

    /** @param decisions decision client resolver @param userContextRunner user context runner */
    public AgentExecutionConfigurer(DecisionClientResolver decisions, UserContextRunner userContextRunner) {
        this(decisions, null, userContextRunner);
    }

    /** @param decisions decision client resolver @param runtimeResources application-owned native runtimes @param userContextRunner user context runner */
    @Autowired
    public AgentExecutionConfigurer(DecisionClientResolver decisions, AgentRuntimeResourceRegistry runtimeResources,
                                    UserContextRunner userContextRunner) {
        this.decisions = decisions;
        this.runtimeResources = runtimeResources;
        this.userContextRunner = userContextRunner;
    }

    /**
     * 校验实际运行时并应用完整配置；客户端归调用方资源生命周期管理。
     * @param agent 已创建引擎
     * @param profile 当前 Agent 配置
     * @param mode 最终编排模式
     * @return 本次独立决策客户端，未启用时为 null
     */
    public DecisionsClient configure(Agent agent, AgentRuntimeProfile profile, AgentMode mode) {
        return configure(agent, profile, mode, null);
    }

    /**
     * 按业务授权的目录装配执行能力及可选状态存储。
     *
     * @param agent 已创建引擎
     * @param profile 当前 Agent 配置
     * @param mode 最终编排模式
     * @param workspace 业务层解析的执行目录；null 时保留底层进程内默认状态
     * @return 本次独立决策客户端，未启用时为 null
     */
    public DecisionsClient configure(Agent agent, AgentRuntimeProfile profile, AgentMode mode, String workspace) {
        return configure(agent, profile, mode, workspace, null);
    }

    /**
     * 在业务目录内按会话隔离压缩基线与原生运行时状态。
     *
     * @param agent 已创建引擎
     * @param profile 当前 Agent 配置
     * @param mode 最终编排模式
     * @param workspace 业务层解析的执行目录
     * @param sessionScope 当前业务会话或调用标识
     * @return 本次独立决策客户端，未启用时为 null
     */
    public DecisionsClient configure(Agent agent, AgentRuntimeProfile profile, AgentMode mode,
                                     String workspace, String sessionScope) {
        AgentExecutionSettings settings = profile.execution();
        settings.validateCapabilities(agent, mode);
        if (com.chua.common.support.ai.agent.AgentTaskOrchestrator.supports(mode)) {
            if (profile.planning() || settings.planMaxTask() > 0 || settings.decision().config().enabled()
                    || settings.retry().maxRetries() > 0 || settings.compression().enabled()) {
                throw new IllegalArgumentException("PIPELINE/FAN_OUT 的决策、重试、压缩与规划请在对应子 Agent 配置");
            }
            agent.executionContext(() -> {
                Object user = userContextRunner == null ? null : userContextRunner.capture();
                ClassLoader loader = Thread.currentThread().getContextClassLoader();
                return task -> () -> {
                    ClassLoader previous = Thread.currentThread().getContextClassLoader();
                    try {
                        Thread.currentThread().setContextClassLoader(loader);
                        Runnable wrapped = userContextRunner == null ? task : userContextRunner.wrap(user, task);
                        wrapped.run();
                    } finally {
                        Thread.currentThread().setContextClassLoader(previous);
                    }
                };
            });
        }
        if (!profile.memory() && !agent.supportedFeatures().contains("memory")) {
            throw new IllegalArgumentException("所选 Agent 运行时不支持关闭原生会话记忆");
        }
        if (profile.maxToolIterations() > 0 && !agent.supportedFeatures().contains("tool-iterations")) {
            throw new IllegalArgumentException("所选 Agent 运行时不支持平台工具轮数配置");
        }
        if (profile.planning() && !agent.supportedFeatures().contains("planning")) {
            throw new IllegalArgumentException("所选 Agent 运行时不支持平台规划工具");
        }
        if (profile.maxTotalTokens() > 0 && !agent.supportedFeatures().contains("budget")) {
            throw new IllegalArgumentException("所选 Agent 运行时不支持 Token 预算熔断");
        }
        DecisionsClient client = null;
        try {
            if (workspace != null && !workspace.isBlank()) {
                AgentRuntimeStateConfigurer.configure(agent, workspace, runtimeResources);
                AgentMemoryConfigurer.configure(agent, profile, workspace, sessionScope);
            }
            if (settings.decision().config().enabled()) {
                client = decisions == null ? null
                        : decisions.client(settings.decision().providerId(), settings.decision().model());
                if (client == null) {
                    throw new IllegalArgumentException("所选决策渠道或模型当前不可用");
                }
                agent.decisionsClient(client);
            }
            settings.apply(agent);
            attachRiskAdjudicator(agent, settings.decision().config(), client);
            return client;
        } catch (RuntimeException | Error failure) {
            if (client != null) {
                try { client.close(); }
                catch (RuntimeException | Error closeFailure) { failure.addSuppressed(closeFailure); }
            }
            throw failure;
        }
    }

    /**
     * 把 AI 风险裁决与既有基础审批门组合，保留硬性人工约束。
     *
     * <p>基础门先执行：低/中风险与管理员 Shell 规则立即生效；AI 只在允许时继续判断。
     * 高风险只有在显式开启自动批准、非危险且非 Shell 工具时才跳过基础门的确认，
     * 危险操作和 Shell 高危仍由基础门收口。</p>
     *
     * @param agent 已创建引擎
     * @param config 决策配置
     */
    private static void attachRiskAdjudicator(Agent agent, AgentDecisionConfig config, DecisionsClient client) {
        if (!config.enabled() || !config.riskAssessment() || !agent.supportedFeatures().contains("decision-risk")) {
            return;
        }
        AgentRiskAdjudicator base = agent.riskAdjudicator();
        DecisionsAgentRiskAdjudicator decisions = new DecisionsAgentRiskAdjudicator(
                client, config.autoApproveHighRisk(), config.minimumConfidence());
        agent.riskAdjudicator(request -> {
            if (base != null && canAutoApproveHighRisk(request, config)) {
                AgentRiskDecision decision = decisions.adjudicate(request);
                if (decision.verdict() != AgentRiskDecision.Verdict.ALLOW) {
                    return decision;
                }
                AgentRiskDecision baseDecision = base instanceof BypassableRiskAdjudicator bypassable
                        ? bypassable.adjudicate(request, true) : base.adjudicate(request);
                return baseDecision.verdict() == AgentRiskDecision.Verdict.ALLOW ? decision : baseDecision;
            }
            if (base != null) {
                AgentRiskDecision baseDecision = base.adjudicate(request);
                if (baseDecision.verdict() != AgentRiskDecision.Verdict.ALLOW) {
                    return baseDecision;
                }
            }
            return decisions.adjudicate(request);
        });
    }

    /**
     * 判断基础门是否只是高风险确认，而本次配置允许 AI 自动批准。
     *
     * @param baseDecision 基础门结论
     * @param request 裁决请求
     * @param config 决策配置
     * @return true 表示 AI 可以接管高风险自动批准
     */
    private static boolean canAutoApproveHighRisk(AgentRiskRequest request, AgentDecisionConfig config) {
        return config.autoApproveHighRisk()
                && ToolRiskPolicy.RISK_HIGH.equalsIgnoreCase(request.effectiveRiskLevel())
                && !ToolRiskPolicy.isDangerous(request.effectiveRiskLevel())
                && !ToolRiskPolicy.isShellAction(request.toolName());
    }
}
