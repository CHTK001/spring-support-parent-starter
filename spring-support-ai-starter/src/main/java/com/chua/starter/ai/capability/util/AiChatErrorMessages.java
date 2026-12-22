package com.chua.starter.ai.capability.util;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 对话错误文案脱敏工具。
 *
 * <p>流式/同步对话失败时，底层异常可能来自 Agent 运行时、插件宿主或框架适配层，
 * 其 {@code getMessage()} 里常带类名、配置文件名与开发者提示（例如
 * {@code opencode.json}、{@code McpManager}、调用栈片段）。这些内容只应出现在
 * 服务端日志里，不能直接下发给最终用户：既暴露实现细节，也无法指导用户操作。</p>
 *
 * <p>本工具只对「明显属于内部实现」的异常做脱敏；业务上可读的错误
 * （无可用模型、上游限流、超时等）保持原文，避免把可操作信息一起吞掉。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public final class AiChatErrorMessages {

    /**
     * 判定为内部实现泄漏的消息片段（命中即脱敏）。
     */
    private static final String[] INTERNAL_MARKERS = {
            "\n\tat ",
            "opencode.json",
            "McpManager",
            "SkillManager",
            "mcpServer(",
            "skillPath(",
            "workspace/.opencode",
            "com.chua.",
            "org.springframework",
            "java.lang."
    };

    private AiChatErrorMessages() {
    }

    /**
     * 把异常转成可下发给前端的错误文案。
     *
     * @param error         原始异常，可为空
     * @param correlationId 用于报障定位的会话/请求标识，可为空
     * @return 已脱敏的用户可读文案
     */
    public static String toUserMessage(Throwable error, String correlationId) {
        String raw = error == null || error.getMessage() == null ? "" : error.getMessage().trim();
        boolean internal = isInternalError(error);
        if (!internal) {
            for (String marker : INTERNAL_MARKERS) {
                if (raw.contains(marker)) {
                    internal = true;
                    break;
                }
            }
        }
        if (!internal) {
            return raw.isEmpty() ? "本轮对话未能完成，请稍后重试" : toUserMessage(raw, correlationId);
        }
        String id = correlationId == null || correlationId.isBlank() ? "-" : correlationId;
        return "AI 服务内部错误，本轮对话未能完成。请稍后重试；如持续失败，请联系管理员并提供请求编号：" + id;
    }

    /**
     * 把「已经变成字符串」的错误文案脱敏（SSE/WS 帧在传输层只有字符串）。
     *
     * @param raw           原始错误文案，可为空
     * @param correlationId 用于报障定位的会话/请求标识，可为空
     * @return 已脱敏的用户可读文案
     */
    public static String toUserMessage(String raw, String correlationId) {
        String text = raw == null ? "" : raw.trim();
        for (String marker : INTERNAL_MARKERS) {
            if (text.contains(marker)) {
                String id = correlationId == null || correlationId.isBlank() ? "-" : correlationId;
                return "AI 服务内部错误，本轮对话未能完成。请稍后重试；如持续失败，请联系管理员并提供请求编号：" + id;
            }
        }
        String lower = text.toLowerCase();
        // 上游账单/余额类错误：保留可操作结论，不再把上游 JSON（含 param/code）整段摊给用户。
        // 注意各家的错误类型命名不统一：OpenAI 系用 insufficient_quota（限流口径另算），
        // StepFun / 部分中转站用单数的 insufficient_credit，因此这里按词干匹配。
        if (lower.contains("insufficient_credit") || lower.contains("insufficient credits")
                || lower.contains("billing error") || lower.contains("balance is too low")
                || lower.contains("insufficient balance") || text.contains("余额不足")
                || text.contains("额度不足")) {
            return "模型服务账户余额不足，请联系管理员充值后重试。";
        }
        // Agent 运行时（opencode）按 <platform>/<model> 解析模型，渠道平台未登记或引擎配置
        // 还没刷新时会抛 ModelUnavailableError，原文只有英文与内部模型名，用户无法据此操作。
        if (lower.contains("model unavailable") || lower.contains("modelunavailable")) {
            return "所选模型在当前会话的 Agent 运行时中不可用（渠道平台未登记或刚变更尚未生效），"
                    + "请重试一次；仍失败请改用其它模型或联系管理员。";
        }
        return text;
    }

    /**
     * 复制事件并脱敏其中的 {@code error} 字段（传输层最后一道兜底）。
     *
     * @param event         原始事件帧，可为空
     * @param correlationId 用于报障定位的会话/请求标识，可为空
     * @return 原事件（无需脱敏）或脱敏后的副本
     */
    public static Map<String, Object> sanitizeEvent(Map<String, Object> event, String correlationId) {
        if (event == null || event.isEmpty()) {
            return event;
        }
        Object error = event.get("error");
        if (!(error instanceof String text) || text.isBlank()) {
            return event;
        }
        String safe = toUserMessage(text, correlationId);
        if (safe.equals(text)) {
            return event;
        }
        Map<String, Object> copy = new LinkedHashMap<>(event);
        copy.put("error", safe);
        return copy;
    }

    /**
     * 判断异常本身是否属于内部实现错误（含 cause 链）。
     *
     * @param error 原始异常，可为空
     * @return 属于内部实现错误返回 true
     */
    private static boolean isInternalError(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof UnsupportedOperationException
                    || t instanceof NoClassDefFoundError
                    || t instanceof NoSuchMethodError
                    || t instanceof ClassCastException
                    || t instanceof NullPointerException) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }
}
