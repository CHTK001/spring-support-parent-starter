package com.chua.starter.common.support.api.cors;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashSet;
import java.util.Set;

/**
 * API跨域配置属性
 * <p>
 * 用于配置跨域请求的相关参数。
 * </p>
 *
 * <h3>配置示例</h3>
 * <pre>
 * plugin:
 *   api:
 *     cors:
 *       enable: true               # 是否开启跨域（字段默认 false；装配 matchIfMissing=true）
 *       pattern:                   # 跨域路径匹配规则（空 = 匹配所有路径 /**）
 *         - /api/**
 *         - /v2/**
 *       allowed-origins:           # 允许的来源域名白名单（空 = 不放行任何跨域来源）
 *         - https://example.com
 *       allowed-methods:           # 允许的方法（空 = 全部方法；显式列表只放行列出的）
 *         - GET
 *         - POST
 *       allow-credentials: false   # 是否允许携带凭证（默认 false；开启前必须配好来源白名单）
 * </pre>
 *
 * @since 2024/12/07
 * @author CH
 */
@ConfigurationProperties(prefix = "plugin.api.cors", ignoreInvalidFields = true)
public class ApiCorsProperties {

    /**
     * 是否开启跨域。
     * <p>YAML：{@code plugin.api.cors.enable}，字段默认 {@code false}；配置类装配条件为
     * {@code matchIfMissing = true}（未配置时默认装配）。</p>
     */
    private boolean enable = false;

    /**
     * 跨域路径白名单。
     * <p>
     * 如果为空，默认匹配所有路径 /**
     * </p>
     * <p>YAML：{@code plugin.api.cors.pattern}，默认空集合（等价 {@code /**}）。</p>
     */
    private Set<String> pattern = new HashSet<>();

    /**
     * 允许的来源域名白名单
     * <p>
     * 为空时<b>不放行任何跨域来源</b>（同源访问不受影响）。
     * 这一项必须与 allowCredentials 成对考虑：一旦 allowCredentials=true，
     * 浏览器就会把带凭证的跨域响应交给脚本，此时来源白名单是唯一防线。
     * </p>
     * <p>
     * 不要填 "*"：Spring 的 allowedOriginPatterns("*") 会把请求里的 Origin
     * 原样反射回 Access-Control-Allow-Origin，配合 allowCredentials=true
     * 等于任意网站都能带着用户凭证读接口响应（2026-10-01 实测确认该行为）。
     * </p>
     * <p>支持端口通配，形如 {@code http://192.168.50.*:8096}（Spring 原生支持）。</p>
     * <p>YAML：{@code plugin.api.cors.allowed-origins}，默认空集合（不放行任何跨域来源）。</p>
     */
    private Set<String> allowedOrigins = new HashSet<>();

    /**
     * 允许跨域的方法（HTTP 方法可配置）。
     * <p>空集合表示放行全部方法（GET/POST/PUT/PATCH/DELETE/HEAD/OPTIONS…）；
     * 显式列表时只放行列出的（预检请求始终按配置判定）。策略中心热更新时
     * 通过 {@link #setAllowedMethods(Set)} 生效，宿主无需重启即可收紧/放宽。
     * </p>
     * <p>YAML：{@code plugin.api.cors.allowed-methods}，默认空集合（全部方法）。</p>
     */
    private Set<String> allowedMethods = new HashSet<>();

    /**
     * 是否允许跨域请求携带凭证（Cookie / Authorization）
     * <p>
     * 默认 false。打开前必须确认 {@link #allowedOrigins} 已配好白名单。
     * </p>
     * <p>YAML：{@code plugin.api.cors.allow-credentials}，默认 {@code false}。</p>
     */
    private boolean allowCredentials = false;

    /**
     * 获取 enable
     *
     * @return enable
     */
    public boolean getEnable() {
        return enable;
    }

    /**
     * 设置 enable
     *
     * @param enable enable
     */
    public void setEnable(boolean enable) {
        this.enable = enable;
    }

    /**
     * 获取 模式
     *
     * @return pattern
     */
    public Set<String> getPattern() {
        return pattern;
    }

    /**
     * 设置 模式
     *
     * @param pattern 模式
     */
    public void setPattern(Set<String> pattern) {
        this.pattern = pattern;
    }

    /**
     * 获取允许的来源域名白名单
     *
     * @return 来源白名单
     */
    public Set<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    /**
     * 设置允许的来源域名白名单
     *
     * @param allowedOrigins 来源白名单
     */
    public void setAllowedOrigins(Set<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins;
    }

    /**
     * 获取允许的方法（空 = 全部方法）
     *
     * @return allowedMethods
     */
    public Set<String> getAllowedMethods() {
        return allowedMethods;
    }

    /**
     * 设置允许的方法（空 = 全部方法）
     *
     * @param allowedMethods 允许的 HTTP 方法集合
     */
    public void setAllowedMethods(Set<String> allowedMethods) {
        this.allowedMethods = allowedMethods;
    }

    /**
     * 是否允许跨域携带凭证
     *
     * @return 是否允许携带凭证
     */
    public boolean isAllowCredentials() {
        return allowCredentials;
    }

    /**
     * 设置是否允许跨域携带凭证
     *
     * @param allowCredentials 是否允许携带凭证
     */
    public void setAllowCredentials(boolean allowCredentials) {
        this.allowCredentials = allowCredentials;
    }
}
