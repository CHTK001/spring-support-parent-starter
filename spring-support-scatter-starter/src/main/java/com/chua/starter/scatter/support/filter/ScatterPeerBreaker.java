package com.chua.starter.scatter.support.filter;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 转发对端熔断器（本节点视角，线程安全）。
 *
 * <p>某实例连续失败达到阈值后进入冷却期：冷却期内不参与转发候选；冷却结束后放行一次探测，
 * 探测成功立刻恢复，失败则重新进入冷却。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class ScatterPeerBreaker {

    /**
     * 连续失败阈值（&le;0 表示熔断未启用，调用方不应创建本实例）。
     */
    private final int threshold;

    /**
     * 冷却时长（毫秒）。
     */
    private final long cooldownMillis;

    /**
     * 各对端状态（key = serverId）。
     */
    private final Map<String, PeerState> states = new ConcurrentHashMap<>();

    /**
     * 构造方法。
     *
     * @param threshold      连续失败阈值
     * @param cooldownMillis 冷却时长（毫秒）
     */
    public ScatterPeerBreaker(int threshold, long cooldownMillis) {
        this.threshold = Math.max(1, threshold);
        this.cooldownMillis = Math.max(0L, cooldownMillis);
    }

    /**
     * 判断某对端当前是否允许参与转发。
     *
     * <p>冷却结束后的首次调用会放行并重置失败计数（半开探测）。</p>
     *
     * @param serverId 对端实例标识
     * @return {@code true} 表示允许
     */
    public boolean allow(String serverId) {
        if (serverId == null) {
            return false;
        }
        PeerState state = states.get(serverId);
        if (state == null) {
            return true;
        }
        synchronized (state) {
            if (state.failures < threshold) {
                return true;
            }
            if (System.currentTimeMillis() >= state.openUntil) {
                state.failures = 0;
                state.openUntil = 0L;
                return true;
            }
            return false;
        }
    }

    /**
     * 记录一次转发成功：立即恢复该对端。
     *
     * @param serverId 对端实例标识
     */
    public void recordSuccess(String serverId) {
        if (serverId != null) {
            states.remove(serverId);
        }
    }

    /**
     * 记录一次转发失败：达到阈值后进入冷却期。
     *
     * @param serverId 对端实例标识
     */
    public void recordFailure(String serverId) {
        if (serverId == null) {
            return;
        }
        PeerState state = states.computeIfAbsent(serverId, key -> new PeerState());
        synchronized (state) {
            state.failures++;
            if (state.failures >= threshold) {
                state.openUntil = System.currentTimeMillis() + cooldownMillis;
            }
        }
    }

    /**
     * 对端熔断状态。
     */
    private static final class PeerState {

        /**
         * 连续失败次数。
         */
        private int failures;

        /**
         * 冷却结束时间戳（毫秒；0 表示未熔断）。
         */
        private long openUntil;
    }
}
