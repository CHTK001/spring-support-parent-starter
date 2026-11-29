package com.chua.starter.account.channel.event;

import com.chua.starter.account.channel.service.ProviderCreditLoginService;
import com.chua.starter.account.channel.store.SysAccountChannel;

import java.util.Map;

/**
 * 渠道余额令牌首次续期失败的同步通知。
 *
 * <p>续期服务完成状态回写尝试后发布，宿主按自身告警管线消费。
 * 保留原实体与 extra 引用，使回写失败或不可变 Map 下的告警仍观察原先的内存状态；
 * 消费方不得异步持有或修改这些引用。投递失败不改变续期结果。</p>
 *
 * @param channel 渠道及本次续期使用的配置
 * @param extra 回写尝试后的原内存配置
 * @param outcome 汇总失败原因
 * @author CH
 */
public record ChannelCreditTokenRejectedEvent(SysAccountChannel channel, Map<String, Object> extra,
                                            ProviderCreditLoginService.RenewOutcome outcome) {
}
