package com.chua.starter.account.channel.view;

import com.chua.starter.account.channel.store.SysAccountChannel;
import java.util.Map;

/**
 * 宿主在渠道基础响应中补充自身运行时的只读字段，不写渠道资产。
 * @author CH
 */
public interface AccountChannelViewContributor {
    /**
     * 在基础身份字段之后补充扩展展示字段。
     * @param provider 渠道实体
     * @param response 渠道响应
     */
    void contribute(SysAccountChannel provider, Map<String, Object> response);
}
