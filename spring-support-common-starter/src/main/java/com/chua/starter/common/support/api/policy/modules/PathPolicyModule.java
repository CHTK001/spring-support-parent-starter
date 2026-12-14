package com.chua.starter.common.support.api.policy.modules;

import com.chua.starter.common.support.api.policy.PathTraversalFilter;
import com.chua.starter.common.support.api.policy.PolicyApplyResult;
import com.chua.starter.common.support.api.policy.PolicyModule;
import com.chua.starter.common.support.api.policy.PolicyValues;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 路径穿透策略模块适配：写回 {@link PathTraversalFilter} 的运行时配置。
 *
 * <p>键：{@code enabled}、{@code excludePaths}（逗号分隔，Ant 风格）。</p>
 */
@RequiredArgsConstructor
public class PathPolicyModule implements PolicyModule {

    /**
     * 模块键。
     */
    public static final String NAME = "path";

    /**
     * 路径穿透过滤器（写回目标）。
     */
    private final PathTraversalFilter filter;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String displayName() {
        return "路径穿透拦截";
    }

    @Override
    public List<String> keys() {
        return List.of("enabled", "excludePaths");
    }

    @Override
    public PolicyApplyResult apply(String trigger, Map<String, Object> config) {
        Boolean enable = config.containsKey("enabled")
                ? PolicyValues.bool(config, "enabled", filter.config().enable()) : null;
        Set<String> exclude = config.containsKey("excludePaths")
                ? PolicyValues.set(config, "excludePaths") : null;
        filter.applyConfig(enable, exclude);
        return PolicyApplyResult.ok(NAME);
    }
}
