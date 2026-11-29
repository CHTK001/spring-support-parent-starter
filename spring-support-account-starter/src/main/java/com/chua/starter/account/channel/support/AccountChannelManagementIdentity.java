package com.chua.starter.account.channel.support;

import com.chua.starter.account.support.AccountUserContext;
import com.chua.starter.common.support.channel.ChannelManagementIdentity;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 渠道管理身份适配：优先使用宿主入口上下文，独立使用时沿用账号模块口径。
 *
 * @author CH
 */
@Component
@RequiredArgsConstructor
public class AccountChannelManagementIdentity {

    /** 宿主可选的身份适配，不选择鉴权实现。 */
    private final ObjectProvider<ChannelManagementIdentity> identities;

    /**
     * 当前用户标识。
     *
     * @return 未登录时为 {@code null}
     */
    public String currentUserId() {
        ChannelManagementIdentity identity = identities.getIfAvailable();
        return identity == null ? AccountUserContext.currentUserId() : identity.currentUserId();
    }

    /**
     * 当前身份是否为渠道管理员。
     *
     * @return 是否允许管理员视图
     */
    public boolean isAdmin() {
        ChannelManagementIdentity identity = identities.getIfAvailable();
        return identity == null ? AccountUserContext.isAdmin() : identity.isAdmin();
    }
}
