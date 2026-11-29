package com.chua.starter.account.channel.event;

import com.chua.starter.account.channel.service.AccountChannelModelService.ModelKey;

import java.util.List;

/**
 * 管理端整批模型行删除结束后的引用清理通知。
 *
 * <p>保留输入次序与重复标识；已有调用方按相邻渠道合并运行态刷新，不能全局去重。</p>
 *
 * @param models 已解析的模型标识序列，包含未命中行的有效标识
 * @author CH
 */
public record ChannelModelsRemovedEvent(List<ModelKey> models) {

    /**
     * 固定模型标识快照，避免发布方后续修改集合。
     *
     * @param models 已解析的模型标识序列
     */
    public ChannelModelsRemovedEvent {
        models = List.copyOf(models);
    }
}
