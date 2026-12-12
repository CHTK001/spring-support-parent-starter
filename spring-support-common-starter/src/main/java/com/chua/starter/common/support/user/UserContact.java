package com.chua.starter.common.support.user;

/**
 * 用户联系方式（按角色解析接收人时的最小出参）。
 *
 * <p>对应 {@link UserQuery#findContactsByRoleKeys} 的返回：用户 ID、用户名、
 * 邮箱与手机号。契约由 {@code spring-support-common-starter} 提供，实现由
 * 部署宿主装配，公共业务模块不直接依赖用户表。</p>
 *
 * @param userId   用户 ID
 * @param username 用户名
 * @param email    邮箱
 * @param phone    手机号
 * @author CH
 * @since 4.0.0.52
 */
public record UserContact(Long userId, String username, String email, String phone) {
}
