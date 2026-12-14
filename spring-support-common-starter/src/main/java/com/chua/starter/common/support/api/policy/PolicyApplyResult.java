package com.chua.starter.common.support.api.policy;

/**
 * 策略模块应用结果。
 *
 * <p>{@code applied} 表示配置已真实落到运行时；仅落文件/仅落库未生效时置 false。
 * {@code requiresRestart} 表示该项必须重启进程才生效，前端据此提示「已保存，重启后生效」，
 * 不得与「已生效」混为一谈。</p>
 *
 * @param module          模块键
 * @param applied         是否已应用到运行时
 * @param requiresRestart 是否需要重启进程才生效
 * @param message         说明文案（给前端展示）
 * @author CH
 * @since 4.0.0.52
 */
public record PolicyApplyResult(String module, boolean applied, boolean requiresRestart, String message) {

    /**
     * 已生效。
     *
     * @param module 模块键
     * @return 成功结果
     */
    public static PolicyApplyResult ok(String module) {
        return new PolicyApplyResult(module, true, false, "已生效");
    }

    /**
     * 已保存但必须重启才生效。
     *
     * @param module  模块键
     * @param message 说明
     * @return 待重启结果
     */
    public static PolicyApplyResult pendingRestart(String module, String message) {
        return new PolicyApplyResult(module, false, true, message);
    }
}
