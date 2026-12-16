package com.chua.starter.common.support.api.policy;

import java.util.List;

/**
 * 策略键的渲染元数据（前端按类型出控件，不再一律单行文本框）。
 *
 * <p>只描述「怎么编辑」，不含业务规则：类型、可选值、数值范围、是否热更、
 * 一句说明。校验仍由 {@link PolicyModule#validate} 在保存前兜底，
 * 前端做的是同一口径的前置提示。</p>
 *
 * @param type    控件类型：{@code bool} / {@code text} / {@code secret} /
 *                {@code list}（逗号分隔多值）/ {@code number} / {@code enum}
 * @param hint    一句话说明（留空则前端回退 i18n 词条）
 * @param options {@code enum} 的可选值（其它类型为空）
 * @param min     {@code number} 的下限（null 不限制）
 * @param max     {@code number} 的上限（null 不限制）
 * @param hot     true = 保存即热更；false = 需重启（默认 true，装配期项显式 false）
 * @author CH
 * @since 4.0.0.52
 */
public record PolicyKeyMeta(String type, String hint, List<String> options,
                            Long min, Long max, boolean hot) {

    /**
     * 最常用形态：热更 + 一句说明。
     *
     * @param type 控件类型
     * @param hint 说明
     * @return 元数据
     */
    public static PolicyKeyMeta of(String type, String hint) {
        return new PolicyKeyMeta(type, hint, List.of(), null, null, true);
    }

    /**
     * 数字形态：带范围。
     *
     * @param hint 说明
     * @param min  下限
     * @param max  上限
     * @return 元数据
     */
    public static PolicyKeyMeta number(String hint, long min, long max) {
        return new PolicyKeyMeta("number", hint, List.of(), min, max, true);
    }

    /**
     * 枚举形态。
     *
     * @param hint    说明
     * @param options 可选值
     * @return 元数据
     */
    public static PolicyKeyMeta options(String hint, String... options) {
        return new PolicyKeyMeta("enum", hint, List.of(options), null, null, true);
    }

    /**
     * 需重启的键（装配期项）。
     *
     * @param type 控件类型
     * @param hint 说明
     * @return 元数据
     */
    public static PolicyKeyMeta restart(String type, String hint) {
        return new PolicyKeyMeta(type, hint, List.of(), null, null, false);
    }
}
