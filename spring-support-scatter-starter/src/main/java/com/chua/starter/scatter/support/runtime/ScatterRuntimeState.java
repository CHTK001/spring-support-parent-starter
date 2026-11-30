package com.chua.starter.scatter.support.runtime;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * scatter 运行期可变状态（本节点视角，线程安全）。
 *
 * <p>承载只影响本进程实例的运维开关：</p>
 * <ul>
 *   <li><b>排空（drain）</b>：暂停本节点的 self-balance 对外转发（请求全部本地处理），
 *       同时把业务端点权重降到 0，降低被使用 weight 策略的对端选中概率；</li>
 *   <li><b>策略覆盖</b>：运行期切换负载均衡策略（不改配置文件）；</li>
 *   <li><b>业务权重</b>：运行期调整本节点业务端点权重。</li>
 * </ul>
 *
 * <p>状态仅存于内存，重启后回到配置缺省值。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class ScatterRuntimeState {

    /**
     * 是否处于排空状态。
     */
    private final AtomicBoolean drained = new AtomicBoolean(false);

    /**
     * 运行期策略覆盖（null / 空白 = 用配置值）。
     */
    private final AtomicReference<String> strategyOverride = new AtomicReference<>();

    /**
     * 当前业务端点权重。
     */
    private final AtomicReference<Double> currentWeight = new AtomicReference<>(1.0D);

    /**
     * 进入排空前记录的权重（用于恢复）。
     */
    private final AtomicReference<Double> weightBeforeDrain = new AtomicReference<>(1.0D);

    /**
     * 是否处于排空状态。
     *
     * @return {@code true} 表示已排空
     */
    public boolean isDrained() {
        return drained.get();
    }

    /**
     * 设置排空状态。
     *
     * @param value 是否排空
     */
    public void setDrained(boolean value) {
        drained.set(value);
    }

    /**
     * 运行期策略覆盖值。
     *
     * @return 覆盖值；未设置返回 {@code null}
     */
    public String strategyOverride() {
        return strategyOverride.get();
    }

    /**
     * 设置运行期策略覆盖；空白表示清除覆盖。
     *
     * @param strategy 策略名
     */
    public void setStrategyOverride(String strategy) {
        strategyOverride.set(strategy == null || strategy.isBlank() ? null : strategy.trim());
    }

    /**
     * 解析生效策略：覆盖值优先，否则用配置缺省值。
     *
     * @param fallback 配置缺省策略
     * @return 生效策略
     */
    public String effectiveStrategy(String fallback) {
        String override = strategyOverride.get();
        return override == null || override.isBlank() ? fallback : override;
    }

    /**
     * 当前业务端点权重。
     *
     * @return 权重
     */
    public double currentWeight() {
        return currentWeight.get();
    }

    /**
     * 设置当前业务端点权重。
     *
     * @param weight 权重
     */
    public void setCurrentWeight(double weight) {
        currentWeight.set(weight);
    }

    /**
     * 进入排空前记录的权重。
     *
     * @return 权重
     */
    public double weightBeforeDrain() {
        return weightBeforeDrain.get();
    }

    /**
     * 记录进入排空前的权重。
     *
     * @param weight 权重
     */
    public void setWeightBeforeDrain(double weight) {
        weightBeforeDrain.set(weight);
    }
}
