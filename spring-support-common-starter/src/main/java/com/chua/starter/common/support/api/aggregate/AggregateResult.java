package com.chua.starter.common.support.api.aggregate;

import java.util.List;

/**
 * 接口聚合结果信封：合并值 + 部分失败明细。
 *
 * <p>{@link AggregateExecutor#aggregate} 保持原签名直接返回合并值（既有调用零改动）；
 * 需要看失败明细的调用方走 {@link AggregateExecutor#aggregateWithReport}。
 * {@code failures} 只在容错模式下非空：每条是 target 类名 + 失败原因，
 * 供日志/监控/上层提示区分「数据没有」与「下游挂了一个」。</p>
 *
 * @param value    合并后的结果（集合类为 List，或单值透传结果）
 * @param failures 部分失败明细（容错模式；不容错时整批已抛出、不会走到这里）
 * @author CH
 * @since 4.0.0.52
 */
public record AggregateResult(Object value, List<String> failures) {

    /**
     * 构造（失败明细做防御拷贝）。
     *
     * @param failures 失败明细（可为 null）
     */
    public AggregateResult {
        failures = failures == null ? List.of() : List.copyOf(failures);
    }

    /**
     * 是否有部分失败被容错跳过。
     *
     * @return true 表示至少一个 target 失败被跳过
     */
    public boolean hasFailures() {
        return !failures.isEmpty();
    }
}
