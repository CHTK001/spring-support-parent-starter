package com.chua.starter.ai.support.manage.service;

import com.chua.starter.ai.support.util.AiUserContext;
import com.chua.starter.common.support.channel.ChannelManagementIdentity;
import org.springframework.stereotype.Component;

/**
 * 将已有的会话及异步身份上下文交给渠道管理入口，不参与渠道业务规则。
 *
 * @author CH
 */
@Component
public class AiChannelManagementIdentity implements ChannelManagementIdentity {

    @Override
    public String currentUserId() {
        return AiUserContext.currentUserId();
    }

    @Override
    public boolean isAdmin() {
        return AiUserContext.isAdmin();
    }
}
