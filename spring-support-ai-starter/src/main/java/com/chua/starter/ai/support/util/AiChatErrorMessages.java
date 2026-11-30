package com.chua.starter.ai.support.util;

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
            return raw.isEmpty() ? "本轮对话未能完成，请稍后重试" : raw;
        }
        String id = correlationId == null || correlationId.isBlank() ? "-" : correlationId;
        return "AI 服务内部错误，本轮对话未能完成。请稍后重试；如持续失败，请联系管理员并提供请求编号：" + id;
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
