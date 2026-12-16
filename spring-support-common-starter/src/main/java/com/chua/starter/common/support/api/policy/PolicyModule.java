package com.chua.starter.common.support.api.policy;

import java.util.Map;

/**
 * 策略模块契约：各业务把自己的策略域注册进统一策略中心。
 *
 * <p>策略中心只负责「配置存取 + 热更新通知 + 注册台账」，不实现任何业务规则：
 * 限流/黑白名单仍归 system，OAuth 配置仍归 oauth，AI 审查仍归 common-ai。
 * 模块通过 {@link #apply(String, Map)} 把保存后的配置落到本模块运行时，
 * 需要重启才生效的项必须在返回的 {@link PolicyApplyResult} 里如实标
 * {@code requiresRestart=true}，禁止伪装已生效。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public interface PolicyModule {

    /**
     * 模块键（全局唯一，台账与配置分组都用它），如 {@code cors} / {@code oauth} / {@code ai-moderation}。
     *
     * @return 模块键
     */
    String name();

    /**
     * 模块显示名（策略中心列表展示用）。
     *
     * @return 显示名
     */
    String displayName();

    /**
     * 当前模块配置的键名（供前端表单渲染与校验）。
     *
     * @return 配置键列表
     */
    java.util.List<String> keys();

    /**
     * 把一份配置应用到本模块运行时。
     *
     * @param trigger 触发来源（{@code save} 保存 / {@code startup} 启动加载）
     * @param config  当前完整配置（键 → 值，值已按字符串/布尔/数字归一）
     * @return 应用结果：是否已生效、是否需要重启
     */
    PolicyApplyResult apply(String trigger, Map<String, Object> config);

    /**
     * 保存前校验（只校验值合法性，不落盘、不应用）。
     *
     * <p>默认实现放行全部——存量模块零改动即兼容。需要强校验的模块
     * （如 codec 的算法枚举、aggregate 的数值范围）覆写本方法，
     * {@link PolicyCenter#validate} 在落盘前调用，拒绝时前端拦下不保存。</p>
     *
     * @param configKey 键名
     * @param value     待保存值（已归一）
     * @return 校验结果；{@code valid=false} 时 {@code message} 为拒绝原因
     */
    default PolicyValidationResult validate(String configKey, Object value) {
        return PolicyValidationResult.ok(name());
    }

    /**
     * 键的渲染元数据（供前端按类型出编辑器，而不是一律单行文本框）。
     *
     * <p>默认返回空表：存量模块零改动，前端按「布尔 → 开关、其余 → 文本」的
     * 老口径兜底。覆写后 {@code /v2/policy-center/modules} 会带上 `keyMetas`，
     * 前端据此渲染多值标签、枚举分段、数字输入与密钥框，并从 `hint` 取字段说明。</p>
     *
     * @return 键名 → 元数据
     */
    default Map<String, PolicyKeyMeta> keyMetas() {
        return Map.of();
    }
}
