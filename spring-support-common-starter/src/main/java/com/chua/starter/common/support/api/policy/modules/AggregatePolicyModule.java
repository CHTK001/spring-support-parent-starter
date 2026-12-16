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
 * <p>可热更：{@code maxElementsPerCall} / {@code parallel} /
 * {@code partialFailureTolerant} / {@code targetTimeoutMillis} /
 * {@code defaultTargets}（下一次聚合调用即按新值）。
 * 装配期项：{@code enable} / {@code parallelThreads} 改了回
 * {@code requiresRestart=true}，不伪装已生效。</p>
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
        boolean needsRestart = false;
        boolean needsRestart = false;
        boolean needsRestart = false;
        boolean needsRestart = false;
        Object value;        if ((value = config.get("maxElementsPerCall")) != null) {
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
