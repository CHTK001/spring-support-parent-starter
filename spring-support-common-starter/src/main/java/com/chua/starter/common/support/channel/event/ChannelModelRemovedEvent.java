package com.chua.starter.common.support.channel.event;

/**
 * 管理端单条模型删除完成后的渠道快照。
 *
 * <p>在删除事务内同步发布，消费方负责清理各自的模型引用。</p>
 *
 * @param providerId 渠道标识
 * @param platform 删除前的渠道平台
 * @param model 模型标识
 * @author CH
 */
public record ChannelModelRemovedEvent(String providerId, String platform, String model) {
}
