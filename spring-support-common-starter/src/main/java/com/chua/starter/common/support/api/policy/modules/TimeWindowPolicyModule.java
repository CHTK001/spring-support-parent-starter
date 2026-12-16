package com.chua.starter.common.support.api.policy.modules;

import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValidationResult;
import com.chua.starter.common.support.api.policy.PolicyValues;
import com.chua.starter.common.support.api.policy.TimeWindowFilter;
import com.chua.starter.common.support.api.policy.TimeWindowGuard;

import java.util.List;
import java.util.Map;

/**
 * 时间区间校验策略模块（{@code time-window}）：把策略文件里的区间配置写回
 * {@link TimeWindowFilter}，保存后下一次请求即按新区间判定。
 *
 * <p>键：{@code enable}（总开关）、{@code windows}（{@code HH:mm-HH:mm} 列表）、
 * {@code toleranceSeconds}（边界容错秒）、{@code days}（星期列表）、
 * {@code excludePaths}（豁免路径）、{@code statusCode}（拒绝码）、{@code message}（拒绝文案）。
 * 非法区间/容错/状态码在保存前被 {@link #validate} 拒绝，不落盘。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class TimeWindowPolicyModule implements PolicyModule {

    /**
     * 模块键。
     */
    public static final String NAME = "time-window";

    private final TimeWindowFilter filter;

    /**
     * 构造。
     *
     * @param filter 时间区间过滤器（热更新写回目标）
     */
    public TimeWindowPolicyModule(TimeWindowFilter filter) {
        this.filter = filter;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String displayName() {
        return "时间区间校验";
    }

    @Override
    public List<String> keys() {
        return List.of("enable", "windows", "toleranceSeconds", "days",
                "excludePaths", "statusCode", "message");
    }

    @Override
    public Map<String, com.chua.starter.common.support.api.policy.PolicyKeyMeta> keyMetas() {
        return Map.of(
                "enable", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of("bool",
                        "总开关（默认关）；误配会切断业务，开启前先确认区间"),
                "windows", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of("list",
                        "允许访问的时间段（逗号分隔，HH:mm-HH:mm）；start>end 视为跨零点，留空=不限制"),
                "toleranceSeconds", com.chua.starter.common.support.api.policy.PolicyKeyMeta.number(
                        "边界容错秒数：起止各放宽该值，吸收时钟偏差", 0, 86400),
                "days", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of("list",
                        "允许的星期（MON~SUN 或 1~7，逗号分隔）；留空=每天"),
                "excludePaths", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of("list",
                        "豁免路径（Ant 风格，逗号分隔，如 /actuator/**）"),
                "statusCode", com.chua.starter.common.support.api.policy.PolicyKeyMeta.number(
                        "区间外的拒绝状态码（400~599）", 400, 599),
                "message", com.chua.starter.common.support.api.policy.PolicyKeyMeta.of("text",
                        "区间外的拒绝文案"));
    }

    @Override
    public PolicyValidationResult validate(String configKey, Object value) {
        switch (configKey) {
            case "windows": {
                List<String> windows = PolicyValues.list(value);
                for (String one : windows) {
                    if (TimeWindowGuard.parseSpan(one) == null) {
                        return PolicyValidationResult.rejected(NAME,
                                "windows 项格式必须是 HH:mm-HH:mm，非法项: " + one);
                    }
                }
                return PolicyValidationResult.ok(NAME);
            }
            case "toleranceSeconds": {
                long n = toLong(value, -1L);
                if (n < 0 || n > 86400) {
                    return PolicyValidationResult.rejected(NAME,
                            "toleranceSeconds 必须在 0~86400，实际: " + value);
                }
                return PolicyValidationResult.ok(NAME);
            }
            case "statusCode": {
                long n = toLong(value, -1L);
                if (n < 400 || n > 599) {
                    return PolicyValidationResult.rejected(NAME,
                            "statusCode 必须是 4xx/5xx（400~599），实际: " + value);
                }
                return PolicyValidationResult.ok(NAME);
            }
            case "days": {
                for (String one : PolicyValues.list(value)) {
                    if (!isValidDay(one)) {
                        return PolicyValidationResult.rejected(NAME,
                                "days 只接受 MON~SUN 或 1~7，非法项: " + one);
                    }
                }
                return PolicyValidationResult.ok(NAME);
            }
            default:
                return PolicyValidationResult.ok(NAME);
        }
    }

    @Override
    public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return new PolicyApplyResult(NAME, true, false, "无时间区间配置，沿用 YAML");
        }
        Boolean enable = config.containsKey("enable")
                ? PolicyValues.bool(config, "enable", filter.config().enable()) : null;
        List<String> windows = config.containsKey("windows")
                ? PolicyValues.list(config, "windows") : null;
        List<String> days = config.containsKey("days")
                ? PolicyValues.list(config, "days") : null;
        Integer tolerance = config.containsKey("toleranceSeconds")
                ? (int) PolicyValues.number(config, "toleranceSeconds", filter.config().guard().toleranceSeconds())
                : null;
        java.util.Set<String> exclude = config.containsKey("excludePaths")
                ? PolicyValues.set(config, "excludePaths") : null;
        Integer status = config.containsKey("statusCode")
                ? (int) PolicyValues.number(config, "statusCode", filter.config().statusCode()) : null;
        String message = config.containsKey("message")
                ? PolicyValues.text(config, "message", filter.config().message()) : null;
        filter.applyConfig(enable, windows, days, tolerance, exclude, status, message);
        return PolicyApplyResult.ok(NAME);
    }

    private static long toLong(Object value, long fallback) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static boolean isValidDay(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String text = raw.trim().toUpperCase(java.util.Locale.ROOT);
        if (text.length() == 1) {
            try {
                int n = Integer.parseInt(text);
                return n >= 1 && n <= 7;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        try {
            java.time.DayOfWeek.valueOf(text);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
