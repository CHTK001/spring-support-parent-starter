package com.chua.starter.common.support.api.policy;

/**
 * 策略保存前校验结果（只校验、不落盘、不应用）。
 *
 * <p>{@code valid=false} 时 {@code message} 给可读原因，前端据此拦截保存，
 * 不把非法值写进策略文件再靠应用阶段回滚。</p>
 *
 * @param module  模块键
 * @param valid   是否合法
 * @param message 说明文案（合法时为「校验通过」）
 * @author CH
 * @since 4.0.0.52
 */
public record PolicyValidationResult(String module, boolean valid, String message) {

    /**
     * 校验通过。
     *
     * @param module 模块键
     * @return 通过结果
     */
    public static PolicyValidationResult ok(String module) {
        return new PolicyValidationResult(module, true, "校验通过");
    }

    /**
     * 校验拒绝。
     *
     * @param module  模块键
     * @param message 拒绝原因
     * @return 拒绝结果
     */
    public static PolicyValidationResult rejected(String module, String message) {
        return new PolicyValidationResult(module, false, message);
    }
}
