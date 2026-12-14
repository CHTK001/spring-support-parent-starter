package com.chua.starter.common.support.api.policy;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 路径穿透拦截配置（{@code plugin.policy.path-traversal.*}）。
 *
 * <p>拦截路径中出现的 {@code ..}、{@code %2e%2e}、反斜杠与双斜杠等穿透形态：
 * 命中直接 400。默认开启；{@code exclude-paths} 为豁免清单（Ant 风格）。</p>
 */
@ConfigurationProperties(prefix = "plugin.policy.path-traversal", ignoreInvalidFields = true)
public class PathTraversalProperties {

    /**
     * 是否开启路径穿透拦截（默认开启）。
     */
    private boolean enable = true;

    /**
     * 豁免路径（Ant 风格，如 {@code /health/**}）。
     */
    private Set<String> excludePaths = new LinkedHashSet<>();

    /**
     * 取得开关。
     *
     * @return 是否开启
     */
    public boolean isEnable() {
        return enable;
    }

    /**
     * 设置开关。
     *
     * @param enable 是否开启
     */
    public void setEnable(boolean enable) {
        this.enable = enable;
    }

    /**
     * 取得豁免路径。
     *
     * @return 豁免路径集合
     */
    public Set<String> getExcludePaths() {
        return excludePaths;
    }

    /**
     * 设置豁免路径。
     *
     * @param excludePaths 豁免路径
     */
    public void setExcludePaths(Set<String> excludePaths) {
        this.excludePaths = excludePaths == null ? new LinkedHashSet<>() : excludePaths;
    }
}
