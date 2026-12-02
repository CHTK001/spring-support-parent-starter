package com.chua.starter.common.support.channel.event;

/**
 * 一次模型导入命令已完成，包括未新增模型的导入。
 * @param providerId 渠道标识
 */
public record ChannelModelsImportedEvent(String providerId) {
}
