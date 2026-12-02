package com.chua.starter.common.support.channel.event;

/**
 * 管理端渠道写入完成的同步通知，在查询响应之前执行，失败是否传播由扩展保留原语义。
 * @param providerId 渠道标识
 * @param platform 平台标识
 * @param operation 写入操作
 * @author CH
 */
public record ChannelSavedEvent(String providerId, String platform, Operation operation) {
    /** 对应管理端原有创建和编辑后的运行时刷新。 */
    public enum Operation { CREATED, UPDATED }
}
