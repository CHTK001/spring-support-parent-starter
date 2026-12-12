package com.chua.starter.common.support.user;

/**
 * 用户选项（用户查询的最小出参）。
 *
 * <p>仅承载下拉项所需字段：用户 ID、用户名、昵称、头像。契约由
 * {@code spring-support-common-starter} 提供，实现由部署宿主装配
 * （如 system 的 {@code SystemUserQuery}），公共业务模块不直接依赖用户表。</p>
 *
 * @param userId   用户 ID
 * @param username 用户名
 * @param nickname 昵称
 * @param avatar   头像地址
 * @author CH
 * @since 4.0.0.52
 */
public record UserOption(Long userId, String username, String nickname, String avatar) {
}
