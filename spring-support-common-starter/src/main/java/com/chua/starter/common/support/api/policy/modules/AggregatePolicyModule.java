package com.chua.starter.common.support.api.policy.modules;

import com.chua.starter.common.support.api.policy.AggregateProperties;
import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValidationResult;

import java.util.List;
import java.util.Map;

/**
 * 接口聚合策略模块（{@code aggregate}）：把策略文件里的聚合项写回
 * {@link AggregateProperties} 运行时对象。
 *
 * <p>全部键都可热更：{@code maxElementsPerCall} / {@code parallel} /
 * {@code partialFailureTolerant} / {@code targetTimeoutMillis} /
 * {@code defaultTargets} 下一次聚合调用即按新值；{@code enable} 由执行门面
 * 每次调用实时读 {@link AggregateProperties}，{@code parallelThreads} 变更时
 * {@code AggregateExecutor} 换池（旧池 shutdown，新池按新线程数建）。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class AggregatePolicyModule implements PolicyModule {

    private final AggregateProperties properties;

    /**
     * 构造。
     *
     * @param properties 聚合属性（装配期 Bean）
     */
    public AggregatePolicyModule(AggregateProperties properties) {
        this.properties = properties;
    }

    @Override
    public String name() {
        return "aggregate";
    }

    @Override
    public String displayName() {
        return "接口聚合";
    }

    @Override
    public List<String> keys() {
        return List.of("enable", "parallel", "maxElementsPerCall", "targetTimeoutMillis",
                "parallelThreads", "partialFailureTolerant", "defaultTargets");
    }

    @Override
    public Map<String, com.chua.starter.common.support.api.policy.PolicyKeyMeta> keyMetas() {
        return Map.ofEntries(
                Map.entry("enable", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "bool", "聚合总开关；关闭时 @ApiAggregate 不生效（下一次调用即按新值）")),
                Map.entry("parallel", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "bool", "逐 target 并行转发；关闭则串行")),
                Map.entry("maxElementsPerCall", com.chua.starter.common.support.api.policy.PolicyKeyMeta.number(
                        "单次聚合元素上限，超限整次拒绝", 1, 100000)),
                Map.entry("targetTimeoutMillis", com.chua.starter.common.support.api.policy.PolicyKeyMeta.number(
                        "单个 target 超时（毫秒）", 1, 600000)),
                Map.entry("parallelThreads", com.chua.starter.common.support.api.policy.PolicyKeyMeta.number(
                        "并行池线程数；改值后执行器换池（旧池关闭）", 1, 32)),
                Map.entry("partialFailureTolerant", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "bool", "部分 target 失败时跳过并记录明细，不整批抛错")),
                Map.entry("defaultTargets", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of(
                        "list", "注解未指定 targets 时使用的默认 target Bean 名（逗号分隔）")));
    }

    @Override
    public PolicyValidationResult validate(String configKey, Object value) {
        return switch (configKey) {
            case "maxElementsPerCall" -> {
                long n = toLongOrNegative(value);
                yield n < 1 || n > 100000
                        ? PolicyValidationResult.rejected(name(),
                        "maxElementsPerCall 必须在 1~100000，实际: " + value)
                        : PolicyValidationResult.ok(name());
            }
            case "parallelThreads" -> {
                long n = toLongOrNegative(value);
                yield n < 1 || n > 32
                        ? PolicyValidationResult.rejected(name(),
                        "parallelThreads 必须在 1~32，实际: " + value)
                        : PolicyValidationResult.ok(name());
            }
            case "targetTimeoutMillis" -> {
                long n = toLongOrNegative(value);
                yield n < 1
                        ? PolicyValidationResult.rejected(name(),
                        "targetTimeoutMillis 必须大于 0，实际: " + value)
                        : PolicyValidationResult.ok(name());
            }
            default -> PolicyValidationResult.ok(name());
        };
    }

    private static long toLongOrNegative(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    @Override
    public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return new PolicyApplyResult(name(), true, false, "无聚合策略配置，沿用 YAML");
        }
        Object value;
        if ((value = config.get("maxElementsPerCall")) != null) {
            properties.setMaxElementsPerCall(toInt(value, properties.getMaxElementsPerCall()));
        }
        if ((value = config.get("parallel")) != null && value instanceof Boolean bool) {
            properties.setParallel(bool);
        }
        if ((value = config.get("partialFailureTolerant")) != null && value instanceof Boolean bool) {
            properties.setPartialFailureTolerant(bool);
        }
        if ((value = config.get("targetTimeoutMillis")) != null) {
            properties.setTargetTimeoutMillis(toLong(value, properties.getTargetTimeoutMillis()));
        }
        if ((value = config.get("defaultTargets")) != null) {
            properties.setDefaultTargets(toStringList(value));
        }
        if ((value = config.get("enable")) != null && value instanceof Boolean bool) {
            properties.setEnable(bool);
        }
        if ((value = config.get("parallelThreads")) != null) {
            properties.setParallelThreads(toInt(value, properties.getParallelThreads()));
        }
        return new PolicyApplyResult(name(), true, false,
                "聚合参数已生效（enable/parallelThreads 下一次聚合调用即按新值）");
    }

    private static int toInt(Object value, int fallback) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static long toLong(Object value, long fallback) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static List<String> toStringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(String::valueOf).toList();
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return List.of();
        }
        return List.of(text.split(","));
    }
}
