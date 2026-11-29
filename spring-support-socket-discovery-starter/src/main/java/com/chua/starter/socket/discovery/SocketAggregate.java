package com.chua.starter.socket.discovery;

import java.util.Set;

/**
 * Socket 存活实例聚合快照。
 *
 * <p>供设置接口对 {@code SocketUrl} 配置行做来源标注：{@code aliveUrls} 是当前服务发现
 * 里的存活实例地址（空集合表示无存活实例，展示端按数据库兜底值展示），
 * {@code lastError} 是最近一次注册/续期失败的原因（无失败为 {@code null}）。</p>
 *
 * @param aliveUrls 存活实例对外地址集合
 * @param lastError 最近一次注册失败的异常消息；无失败为 {@code null}
 * @since 4.0.0.52
 */
public record SocketAggregate(Set<String> aliveUrls, String lastError) {

    /**
     * 空聚合：无存活实例且无注册错误。
     *
     * @return 空聚合快照
     */
    public static SocketAggregate empty() {
        return new SocketAggregate(Set.of(), null);
    }
}
