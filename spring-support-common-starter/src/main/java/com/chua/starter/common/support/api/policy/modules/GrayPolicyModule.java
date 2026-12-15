package com.chua.starter.common.support.api.policy.modules;

import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValidationResult;
import com.chua.starter.common.support.api.policy.PolicyValues;
import com.chua.starter.common.support.api.properties.ApiProperties;

import java.util.List;
import java.util.Map;

/**
 * 灰度发布策略模块（{@code gray}）：把策略文件里的灰度项写回
 * {@link ApiProperties.GrayConfig} 运行时对象，下一次请求即按新值评估，
 * 不另造灰度判定（仍走 {@code ApiGrayEvaluator} + 拦截器同一条链）。
 *
 * <p>可热更：{@code enable} / {@code headerName} /
 * {@code defaultPercentage} / {@code globalUsers} / {@code globalIps} /
 * {@code globalRoles}。白名单列表以逗号分隔落盘文本承载（与其它 list 型键同口径）。
 * 百分比越界在保存前校验阶段直接拒绝，不落盘。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class GrayPolicyModule implements PolicyModule {

    /**
     * 模块键。
     */
    public static final String NAME = "gray";

    private final ApiProperties properties;

    /**
     * 构造。
     *
     * @param properties {@code plugin.api.*} 属性（装配期 Bean，与拦截器共用同一实例）
     */
    public GrayPolicyModule(ApiProperties properties) {
        this.properties = properties;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String displayName() {
        return "灰度发布";
    }

    @Override
    public List<String> keys() {
        return List.of("enable", "headerName", "defaultPercentage",
                "globalUsers", "globalIps", "globalRoles");
    }

    @Override
    public PolicyValidationResult validate(String configKey, Object value) {
        if ("defaultPercentage".equals(configKey)) {
            long n;
            if (value instanceof Number number) {
                n = number.longValue();
            } else {
                try {
                    n = Long.parseLong(String.valueOf(value).trim());
                } catch (NumberFormatException e) {
                    return PolicyValidationResult.rejected(NAME,
                            "defaultPercentage 必须是整数，实际: " + value);
                }
            }
            if (n < 0 || n > 100) {
                return PolicyValidationResult.rejected(NAME,
                        "defaultPercentage 必须在 0~100，实际: " + n);
            }
        }
        if ("headerName".equals(configKey)) {
            String text = value == null ? "" : String.valueOf(value).trim();
            if (!text.isEmpty() && !text.matches("[A-Za-z0-9-]+")) {
                return PolicyValidationResult.rejected(NAME,
                        "headerName 只能含字母/数字/连字符，实际: " + text);
            }
        }
        return PolicyValidationResult.ok(NAME);
    }

    @Override
    public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
        if (config == null || config.isEmpty()) {
            return new PolicyApplyResult(NAME, true, false, "无灰度策略配置，沿用 YAML");
        }
        ApiProperties.GrayConfig gray = properties.getGray();
        if (gray == null) {
            return new PolicyApplyResult(NAME, false, false, "灰度配置未装配（plugin.api.gray）");
        }
        if (config.containsKey("enable")) {
            gray.setEnable(PolicyValues.bool(config, "enable", gray.isEnable()));
        }
        if (config.containsKey("headerName")) {
            String header = PolicyValues.text(config, "headerName", gray.getHeaderName());
            if (!header.isBlank()) {
                gray.setHeaderName(header.trim());
            }
        }
        if (config.containsKey("defaultPercentage")) {
            long n = PolicyValues.number(config, "defaultPercentage", gray.getDefaultPercentage());
            gray.setDefaultPercentage((int) Math.min(100, Math.max(0, n)));
        }
        if (config.containsKey("globalUsers")) {
            gray.setGlobalUsers(new java.util.ArrayList<>(PolicyValues.set(config, "globalUsers")));
        }
        if (config.containsKey("globalIps")) {
            gray.setGlobalIps(new java.util.ArrayList<>(PolicyValues.set(config, "globalIps")));
        }
        if (config.containsKey("globalRoles")) {
            gray.setGlobalRoles(new java.util.ArrayList<>(PolicyValues.set(config, "globalRoles")));
        }
        return PolicyApplyResult.ok(NAME);
    }
}
