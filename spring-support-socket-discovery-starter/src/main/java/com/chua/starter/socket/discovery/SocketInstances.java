package com.chua.starter.socket.discovery;

import java.util.List;

/**
 * Socket 存活实例明细快照。
 *
 * <p>与 {@link SocketAggregate} 对称：{@code instances} 为当前服务发现里的存活实例
 * 明细（空列表表示无存活实例，展示端按数据库兜底值展示），{@code lastError} 为
 * 最近一次注册/续期失败的原因（无失败为 {@code null}）。</p>
 *
 * @param instances 存活实例明细列表（只读）
 * @param lastError 最近一次注册失败的异常消息；无失败为 {@code null}
 * @since 4.0.0.53
 */
public record SocketInstances(List<SocketInstanceDetail> instances, String lastError) {

    /**
     * 空明细：无存活实例且无注册错误。
     *
     * @return 空明细快照
     */
    public static SocketInstances empty() {
        return new SocketInstances(List.of(), null);
    }
}
