package com.chua.starter.common.support.idempotent;

import lombok.Data;

import java.time.Duration;

/**
 * 幂等配置（按业务模块绑定各自的 {@code plugin.<模块>.idempotent} 前缀）。
 *
 * <p>为什么放在 common-starter：签到、打卡等业务模块都要「幂等提供者 + 锁类型」可配置，
 * 装配与校验只有一份实现，避免各模块各写一套默认值把分布式部署写死成单机对象锁。</p>
 *
 * @since 4.0.0.51
 */
@Data
public class IdempotentProperties {

    /** 是否启用幂等（false 时退化为进程内 memory 提供者：单实例内仍防重复） */
    private boolean enabled = true;

    /**
     * 幂等提供者 SPI 名：{@code lock}（默认，锁互斥 + 防重放）、{@code kv}（KV 原子抢占）、
     * {@code memory}（仅进程内）、{@code default}（同 memory）。
     */
    private String provider = "lock";

    /**
     * 锁实现 SPI 名（provider=lock 时生效）：{@code object}（默认，单 JVM）、
     * {@code redis}（分布式，需宿主装配 RedissonClient）、{@code filesystem}、{@code semaphore}、{@code circular}。
     */
    private String lockType = "object";

    /** 等待锁的最长毫秒 */
    private long lockWaitMs = 3000L;

    /**
     * 严格模式：按名取不到锁实现时直接失败，不静默回落本地对象锁。
     *
     * <p>默认开启——静默回落会让分布式部署的幂等「看起来生效、实际不生效」。</p>
     */
    private boolean strictLock = true;

    /** provider=kv 时的 KvEngine SPI 名；留空取优先级最高的实现 */
    private String kv = "";

    /** 幂等记录有效期（秒），默认 600 */
    private long ttlSeconds = 600L;

    /**
     * 幂等记录有效期。
     *
     * @return TTL，非法值回落 600 秒
     */
    public Duration ttl() {
        long seconds = ttlSeconds <= 0 ? 600L : ttlSeconds;
        return Duration.ofSeconds(seconds);
    }
}
