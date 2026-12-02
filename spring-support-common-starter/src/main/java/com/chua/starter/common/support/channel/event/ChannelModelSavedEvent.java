package com.chua.starter.common.support.channel.event;

/**
 * 模型管理写入完成后的同步通知，消费失败须传播到原事务。
 *
 * @param providerId 渠道标识
 * @param platform 渠道平台
 * @param operation 管理操作
 */
public record ChannelModelSavedEvent(String providerId, String platform, Operation operation) {

    /** 模型管理命令的写入类型。 */
    public enum Operation {
        CREATED,
        UPDATED,
        RENAMED
    }
}
