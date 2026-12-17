package com.chua.starter.common.support.annotations;

import com.chua.starter.common.support.auth.PrincipalScope;
import org.springframework.core.annotation.AliasFor;

import java.lang.annotation.*;

/**
 * 权限注解
 * <p>用于标记方法需要特定权限才能访问</p>
 *
 * @since 2022/7/29 8:23
 * @author CH
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Permission {
    
    /**
     * 权限标识列表
     * <p>可配置多个权限标识，用户拥有其中任一权限即可访问该方法</p>
     * <p>示例：{@code @Permission({"login:create", "admin"})}</p>
     *
     * @return 权限标识数组
     */
    @AliasFor("permission")
    String[] value() default {};

    /**
     * 权限标识列表(与值属性互为别名)
     * <p>可配置多个权限标识，用户拥有其中任一权限即可访问该方法</p>
     * <p>示例：{@code @Permission(permission = {"login:create", "admin"})}</p>
     *
     * @return 权限标识数组
     */
    @AliasFor("value")
    String[] permission() default {};
    
    /**
     * 角色标识列表
     * <p>可配置多个角色标识，用户拥有其中任一角色即可访问该方法</p>
     * <p>示例：{@code @Permission(role = {"ADMIN", "USER"})}</p>
     *
     * @return 角色标识数组
     */
    String[] role() default {};

    /**
     * 权限作用域：声明「这个接口允许哪类调用方访问」，与 role/permission 正交。
     *
     * <ul>
     *   <li>{@code NONE}（默认）：不限，任何通过既有鉴权的调用方都可访问（不改变存量行为）；</li>
     *   <li>{@code USER}：仅本系统登录用户；纯鉴权接入方（team 凭据）访问返回 403；</li>
     *   <li>{@code TEAM}：仅纯鉴权接入方（AK/SK、AppKey）；本地登录用户访问返回 403。</li>
     * </ul>
     *
     * <p>标 {@code TEAM} 的端点需要同时 {@code @TokenForIgnore}：纯凭据过滤器在令牌过滤器之前接管，
     * 否则请求会先被令牌鉴权拒绝。{@code TEAM} 身份不参与本地角色/权限判定，
     * 其可访问范围由凭据自身的路径白名单与限额约束。</p>
     *
     * @return 作用域
     */
    PrincipalScope scope() default PrincipalScope.NONE;
}

