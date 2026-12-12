package com.chua.starter.scatter.support.event;

import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.network.discovery.Event;

/**
 * scatter 成员变更事件（Spring 事件）。
 *
 * <p>由 {@link ScatterMemberEventBridge} 把 utils 层 scatter 的成员变更回调
 * （ADD / UPDATE / REMOVE / ONLINE / OFFLINE）转成 Spring 应用事件，供宿主订阅后
 * 做实时推送、审计或指标登记。</p>
 *
 * @param serviceName 服务分组（发现路径）
 * @param event       变更类型
 * @param discovery   变更后的成员条目快照
 * @author CH
 * @since 4.0.0.51
 */
public record ScatterMemberEvent(String serviceName, Event event, Discovery discovery, long occurredAtMillis) {

    /**
     * 无时间戳构造（历史兼容）。
     *
     * @param serviceName 服务分组（发现路径）
     * @param event       变更类型
     * @param discovery   变更后的成员条目快照
     */
    public ScatterMemberEvent(String serviceName, Event event, Discovery discovery) {
        this(serviceName, event, discovery, 0L);
    }
}
