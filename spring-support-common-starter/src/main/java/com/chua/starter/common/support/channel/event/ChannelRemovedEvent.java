package com.chua.starter.common.support.channel.event;

import java.util.List;

/**
 * 渠道级联删除后的不可变快照，由消费方清理自己持有的引用。
 *
 * <p>在删除事务内同步发布；监听器失败会使渠道删除一并回滚。
 * 模型名必须在删除前采集，消费方不再回查已经删除的模型行。</p>
 *
 * @param providerId 被删除的渠道标识
 * @param platform 被删除的渠道平台
 * @param ownedModels 删除前归属该渠道的模型名
 * @author CH
 */
public record ChannelRemovedEvent(String providerId, String platform, List<String> ownedModels) {

    /**
     * 防止发布方或监听器改写模型快照。
     */
    public ChannelRemovedEvent {
        ownedModels = List.copyOf(ownedModels);
    }
}
