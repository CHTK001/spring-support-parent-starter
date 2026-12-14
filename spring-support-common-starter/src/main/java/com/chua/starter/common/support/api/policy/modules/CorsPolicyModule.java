package com.chua.starter.common.support.api.policy.modules;

import com.chua.starter.common.support.api.cors.ApiCorsProperties;
import com.chua.starter.common.support.api.cors.DynamicCorsConfigurationSource;
import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValues;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * CORS 策略模块适配：把策略中心配置写回 {@link ApiCorsProperties}，
 * 动态数据源 ({@link DynamicCorsConfigurationSource}) 下一次请求即生效。
 *
 * <p>键：{@code enabled}（不写回属性，仅记录意图，过滤器装配开关不变）、
 * {@code allowedOrigins}（逗号分隔）、{@code allowedMethods}（逗号分隔，空 = 全部）、
 * {@code allowCredentials}、{@code patterns}（逗号分隔）。</p>
 */
@Slf4j
@RequiredArgsConstructor
public class CorsPolicyModule implements PolicyModule {

    /**
     * 模块键。
     */
    public static final String NAME = "cors";

    /**
     * CORS 属性 Bean（写回目标）。
     */
    private final ApiCorsProperties properties;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String displayName() {
        return "跨域 CORS";
    }

    @Override
    public List<String> keys() {
        return List.of("enabled", "allowedOrigins", "allowedMethods", "allowCredentials", "patterns");
    }

    @Override
    public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
        if (config.containsKey("allowedOrigins")) {
            Set<String> origins = PolicyValues.set(config, "allowedOrigins");
            properties.setAllowedOrigins(origins);
            log.info("[policy:cors] 来源白名单已更新: {}", origins);
        }
        if (config.containsKey("allowedMethods")) {
            Set<String> methods = DynamicCorsConfigurationSource.normalizeMethods(PolicyValues.set(config, "allowedMethods"));
            properties.setAllowedMethods(methods);
            log.info("[policy:cors] 允许方法已更新: {}（空 = 全部方法）", methods);
        }
        if (config.containsKey("allowCredentials")) {
            boolean credentials = PolicyValues.bool(config, "allowCredentials", properties.isAllowCredentials());
            properties.setAllowCredentials(credentials);
        }
        if (config.containsKey("patterns")) {
            Set<String> patterns = PolicyValues.set(config, "patterns");
            properties.setPattern(patterns);
        }
        return PolicyApplyResult.ok(NAME);
    }
}
