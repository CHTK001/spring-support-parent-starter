package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.AgentRiskDecision;
import com.chua.common.support.ai.agent.AgentRiskRequest;

/**
 * 支持组合式高风险放行的风险裁决门。
 *
 * <p>基础人工审批门实现本契约后，{@link AgentExecutionConfigurer} 才能在开启 AI 自动批准时
 * 询问基础门是否允许由 AI 接管「高风险但非危险、非 Shell」的裁决；Shell 权限与管理员边界
 * 仍由基础门自行收口。未实现本契约的基础门始终按 {@link #adjudicate(AgentRiskRequest)} 处理。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface BypassableRiskAdjudicator {

    /**
     * 在允许 AI 接管高风险裁决的语义下调用基础审批门。
     *
     * @param request           裁决请求
     * @param aiHighRiskAllowed 是否允许高风险由 AI 裁决
     * @return 裁决结论
     */
    AgentRiskDecision adjudicate(AgentRiskRequest request, boolean aiHighRiskAllowed);
}
