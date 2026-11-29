package com.chua.starter.common.support.channel;

/**
 * 渠道管理入口的身份读取契约。
 *
 * <p>宿主适配已经完成鉴权的身份上下文；不在渠道模块重新解析令牌，
 * 也不改变其他账号业务既有的归属读取规则。</p>
 *
 * @author CH
 */
public interface ChannelManagementIdentity {

    /**
     * 读取当前用户标识，保留宿主的请求、会话及异步身份优先级。
     *
     * @return 未登录时为 {@code null}
     */
    String currentUserId();

    /**
     * 判断当前身份是否可使用渠道管理的管理员视图。
     *
     * @return 管理员返回 {@code true}
     */
    boolean isAdmin();
}
