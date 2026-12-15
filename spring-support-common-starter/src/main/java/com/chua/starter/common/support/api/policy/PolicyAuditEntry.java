package com.chua.starter.common.support.api.policy;

import java.time.Instant;

/**
 * 策略变更审计条目（内存流水，只记摘要不回显密钥原文）。
 *
 * <p>由 {@link PolicyCenter} 在每次 save/delete 后追加；进程重启即清空，
 * 不是持久化台账——持久化在 {@link PolicyRow}，本流水只供页面排查
 * 「谁在什么时候改了哪一行」。密钥类键的值只记掩码。</p>
 *
 * @param module     模块键
 * @param configKey  配置键名
 * @param action     动作（save / delete）
 * @param valueSummary 值摘要（密钥掩码；其余为落盘文本，超 120 字截断）
 * @param applied    是否已应用到运行时
 * @param requiresRestart 是否需要重启
 * @param at         变更时刻（ISO Instant）
 * @param traceId    串联标识（优先取请求头，见 PolicyTraceContext）
 * @author CH
 * @since 4.0.0.52
 */
public record PolicyAuditEntry(
        String module,
        String configKey,
        String action,
        String valueSummary,
        boolean applied,
        boolean requiresRestart,
        Instant at,
        String traceId) {

    /**
     * 兼容构造（无 traceId 时为空串）：存量调用点与序列化不受影响。
     *
     * @param module          模块键
     * @param configKey       配置键名
     * @param action          动作
     * @param valueSummary    值摘要
     * @param applied         是否已应用到运行时
     * @param requiresRestart 是否需要重启
     * @param at              变更时刻
     */
    public PolicyAuditEntry(String module, String configKey, String action, String valueSummary,
                            boolean applied, boolean requiresRestart, Instant at) {
        this(module, configKey, action, valueSummary, applied, requiresRestart, at, "");
    }

    /**
     * 紧凑构造：traceId 空值归一。
     */
    public PolicyAuditEntry {
        traceId = traceId == null ? "" : traceId;
    }

    /**
     * 密钥类键判别（与 PolicyController 掩码同一口径，避免两处名单分叉）。
     *
     * @param key 键名
     * @return true 表示密钥键
     */
    public static boolean isSecretKey(String key) {
        if (key == null) {
            return false;
        }
        String lower = key.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("secret") || lower.contains("password")
                || lower.equals("codecrequestkey") || lower.equals("apikey")
                || (lower.contains("key") && !lower.contains("tokenname")
                && !lower.contains("cookiename") && !lower.contains("alias"));
    }

    /**
     * 值摘要：密钥一律掩码，其余截断到 120 字。
     *
     * @param key   键名
     * @param value 原值文本
     * @return 摘要
     */
    public static String summarize(String key, String value) {
        if (isSecretKey(key)) {
            return "******";
        }
        if (value == null) {
            return "";
        }
        return value.length() > 120 ? value.substring(0, 120) + "…" : value;
    }
}
