package com.chua.starter.common.support.auth;

/**
 * 权限作用域：标识「调用方是什么身份」，与角色/权限正交。
 *
 * <ul>
 *   <li>{@link #NONE}：不限（默认，任何通过既有鉴权的调用方都可访问）；</li>
 *   <li>{@link #USER}：仅本系统登录用户（本地令牌鉴权通过）；</li>
 *   <li>{@link #TEAM}：仅纯鉴权的接入方（AK/SK、AppKey 等第三方凭据，没有登录态）。</li>
 * </ul>
 *
 * <p>端点用 {@code @Permission(scope = ...)} 声明；未声明即 NONE，保持既有行为不变。</p>
 *
 * @author CH
 * @since 4.0.0.61
 */
public enum PrincipalScope {

    /**
     * 不限身份域。
     */
    NONE,

    /**
     * 本系统登录用户。
     */
    USER,

    /**
     * 纯鉴权接入方（无登录态）。
     */
    TEAM;

    /**
     * 解析作用域名（大小写不敏感，空值返回 {@link #NONE}）。
     *
     * @param value 作用域名
     * @return 作用域
     */
    public static PrincipalScope parse(String value) {
        if (value == null || value.isBlank()) {
            return NONE;
        }
        for (PrincipalScope scope : values()) {
            if (scope.name().equalsIgnoreCase(value.trim())) {
                return scope;
            }
        }
        return NONE;
    }

    /**
     * 判定实际身份域是否满足声明要求。
     *
     * @param actual 实际身份域
     * @return 满足返回 true
     */
    public boolean allows(PrincipalScope actual) {
        return this == NONE || (actual != null && actual == this);
    }
}
