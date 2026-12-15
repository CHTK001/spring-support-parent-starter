package com.chua.starter.common.support.api.policy;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 接口聚合配置（{@code plugin.policy.aggregate.*}）。
 *
 * <p>与策略中心同属 {@code plugin.policy} 前缀：策略文件可覆盖这些值，
 * 但聚合的装配期开关（{@code enable}）与线程池规模只在启动时读取，
 * 保存后需重启才生效的要如实回执 {@code requiresRestart}——本类只承载
 * YAML 默认值与运行时可调项的装配读取，热更新经
 * {@link AggregatePolicyModule} 写回本对象。</p>
 */
@ConfigurationProperties(prefix = "plugin.policy.aggregate", ignoreInvalidFields = true)
public class AggregateProperties {

    /**
     * 是否启用接口聚合（默认开启；关闭时 {@code @ApiAggregate} 不生效，
     * 方法按普通批量方法执行）。
     */
    private boolean enable = true;

    /**
     * 默认并行策略（默认串行）。注解 {@code parallel=true} 时覆盖本值；
     * 并行执行走本模块自带的小线程池，不占用业务线程池。
     */
    private boolean parallel = false;

    /**
     * 单次入参集合的元素上限（默认 200）。超限直接拒绝整次调用，
     * 不截断、不静默丢元素。注解 {@code maxElements} 大于 0 时覆盖本值。
     */
    private int maxElementsPerCall = 200;

    /**
     * 单个 target 的调用超时（毫秒，默认 5000）。仅并行模式生效：
     * 超时算失败，按 {@code partialFailureTolerant} 处理。
     */
    private long targetTimeoutMillis = 5000L;

    /**
     * 并行线程数（默认 4，上限 32）。仅并行模式用于建池。
     */
    private int parallelThreads = 4;

    /**
     * 部分失败时是否继续聚合其余 target（默认容错）。
     * 注解 {@code partialFailureTolerant} 显式声明时覆盖本值。
     */
    private boolean partialFailureTolerant = true;

    /**
     * 全局默认 target Bean 名列表。注解未声明 targets 时用此列表；
     * 时间长了各业务应在各自方法上显式声明，这里只作兜底。
     */
    private List<String> defaultTargets = new ArrayList<>();

    public boolean isEnable() {
        return enable;
    }

    public void setEnable(boolean enable) {
        this.enable = enable;
    }

    public boolean isParallel() {
        return parallel;
    }

    public void setParallel(boolean parallel) {
        this.parallel = parallel;
    }

    public int getMaxElementsPerCall() {
        return maxElementsPerCall;
    }

    public void setMaxElementsPerCall(int maxElementsPerCall) {
        this.maxElementsPerCall = maxElementsPerCall;
    }

    public long getTargetTimeoutMillis() {
        return targetTimeoutMillis;
    }

    public void setTargetTimeoutMillis(long targetTimeoutMillis) {
        this.targetTimeoutMillis = targetTimeoutMillis;
    }

    public int getParallelThreads() {
        return parallelThreads;
    }

    public void setParallelThreads(int parallelThreads) {
        this.parallelThreads = parallelThreads;
    }

    public boolean isPartialFailureTolerant() {
        return partialFailureTolerant;
    }

    public void setPartialFailureTolerant(boolean partialFailureTolerant) {
        this.partialFailureTolerant = partialFailureTolerant;
    }

    public List<String> getDefaultTargets() {
        return defaultTargets;
    }

    public void setDefaultTargets(List<String> defaultTargets) {
        this.defaultTargets = defaultTargets == null ? new ArrayList<>() : defaultTargets;
    }
}
