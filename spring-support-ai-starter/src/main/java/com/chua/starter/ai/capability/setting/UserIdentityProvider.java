package com.chua.starter.ai.capability.setting;

/**
 * 当前调用方用户标识提供者（能力模块读取用户级覆盖时用）。
 *
 * <p>实现由 api 业务侧提供（例如接入平台 OAuth 会话）；无请求上下文、未登录或取不到身份时
 * 返回 {@code null} 或空白，调用方据此回落全局层。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface UserIdentityProvider {

    /**
     * 当前登录用户标识。
     *
     * @return 用户标识；无身份时返回 {@code null} 或空白
     */
    String currentUserId();

    /**
     * 当前登录用户标识（要求必须已登录）。
     *
     * @return 非空用户标识
     * @throws IllegalStateException 未登录时
     */
    default String requireUserId() {
        String userId = currentUserId();
        if (userId == null || userId.isBlank()) {
            throw new IllegalStateException("请先登录");
        }
        return userId;
    }

    /**
     * 当前登录用户是否管理员。
     *
     * <p>默认 {@code false}；由 api 业务侧按平台角色（超级管理员或管理员）实现。</p>
     *
     * @return 管理员返回 {@code true}
     */
    default boolean isAdmin() {
        return false;
    }
}
