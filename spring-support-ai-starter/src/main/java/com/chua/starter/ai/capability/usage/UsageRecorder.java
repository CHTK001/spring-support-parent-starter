package com.chua.starter.ai.capability.usage;

import com.chua.common.support.ai.AiUsage;

/**
 * 用量记录契约（能力侧只声明「记一笔」，落库、统计与计费在业务侧实现）。
 *
 * <p>能力模块调用模型后需要把一次用量交给业务侧记账，但用量表（{@code sys_ai_usage*}）、
 * 价格快照、模型别名与计费口径都属于 AI 业务，不能下沉到能力模块。</p>
 *
 * <p>实现方应保证：记录失败不影响已生成的回复（只告警）、同一请求幂等、
 * 按实现方的价格口径折算金额。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface UsageRecorder {

    /**
     * 记录一次模型调用用量。
     *
     * @param record 用量明细
     */
    void record(UsageRecord record);

    /**
     * 用量明细。
     *
     * @param groupName 分组（如 rag / paper / input）
     * @param provider  供应商标识
     * @param model     模型名
     * @param callType  调用来源（审计与统计维度）
     * @param usage     Token 用量（模型回传，可为空表示上游未给）
     * @param requestId 请求标识，用于幂等与串联
     * @param userId    归属用户，可为空表示全局
     * @param source    触发来源（如 sse / websocket / job），可为空
     */
    record UsageRecord(String groupName,
                       String provider,
                       String model,
                       String callType,
                       AiUsage usage,
                       String requestId,
                       String userId,
                       String source) {
    }
}
