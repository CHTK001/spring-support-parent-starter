package com.chua.starter.ai.support.service;

import com.chua.starter.ai.support.stream.ChatStreamRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 会话停止业务：一次「关闭执行」同时结束活跃轮次与其待审批单。
 *
 * <p>停止不只是关流：等待人工审批的轮次已经暂停，若只中断 Agent 而不关闭审批单，
 * 审批卡会保留到 TTL，用户还能对已停止的会话批准并触发意外恢复。停止语义属于
 * 业务编排，统一收口在本服务，SSE / WebSocket / 兼容 API 三个入口只做传输适配。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatStopService {

    /**
     * 活跃轮次注册表
     */
    private final ChatStreamRegistry registry;

    /**
     * 审批单服务
     */
    private final AgentApprovalService agentApprovalService;

    /**
     * 停止指定会话的活跃轮次，并关闭其待审批单。
     *
     * <p>归属校验与「无活跃轮次时幂等成功」沿用 {@link ChatStreamRegistry#requestStop}；
     * 审批单关闭失败只记日志，不影响停止本身。</p>
     *
     * @param sessionId   会话标识（前端 sessionUid / 兼容 API 的 conversationId）
     * @param actorUserId 操作人；为空时仅停止轮次，不关闭审批单
     * @return 本次真正关闭的审批单数
     */
    public int stop(String sessionId, String actorUserId) {
        registry.requestStop(sessionId, actorUserId);
        if (actorUserId == null || actorUserId.isBlank()) {
            return 0;
        }
        return agentApprovalService.cancelPendingForSession(sessionId, actorUserId, "会话已停止");
    }
}
