package com.chua.starter.job.redis;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.spring.support.configuration.SpringBeanUtils;
import com.chua.starter.job.support.cluster.LeaderElectionResolver;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/**
 * 基于 Redis 的选主实现（SPI 键 {@code redis}）。
 *
 * <p>语义与 {@code MysqlLeaderElectionResolver} 逐条对齐：抢租约 / 续约 / 释放。
 * 租约用键的 TTL 表达，"过期"由 Redis 自己判定，不依赖任何节点的本机时钟。</p>
 *
 * <p><b>键</b>：{@code job:leader:{命名空间}}，值为持有者 nodeId。</p>
 *
 * <p>本实现由独立的 job-redis 扩展提供，通过实现模块内的
 * {@code META-INF/extensions/com.chua.starter.job.support.cluster.LeaderElectionResolver}
 * 登记 {@code redis} 别名；调度核心不再携带 Redis 客户端。</p>
 *
 * <p><b>为什么是无参构造</b>：{@code ServiceProvider} 带参实例化按<b>实参运行时类</b>精确匹配
 * 构造器，接口类型的依赖注不进来；故依赖改由 utils 层工具 {@link SpringBeanUtils}
 * 在首次使用时惰性获取，构造器保持无参，走纯 SPI 通道。</p>
 *
 * <p><b>重要约束</b>：本实现与数据库实现的租约存在<b>不同存储</b>里，彼此不可见。
 * 同一集群必须用同一种实现，否则两个节点会各自当选（双 leader）。</p>
 *
 * <p><b>失败语义</b>：Redis 不可用时一律返回"未抢到 / 续约失败"，
 * 绝不把异常静默当成抢到——否则 Redis 抖动会变成双 leader。
 * 注意：这不会自动回落到数据库实现（回落只发生在装配期），属已知取舍。</p>
 *
 * @since 4.0.0.42
 * @author CH
 */
@Spi("redis")
@Slf4j
public class RedisLeaderElectionResolver implements LeaderElectionResolver {

    /**
     * 键前缀
     */
    private static final String KEY_PREFIX = "job:leader:";

    /**
     * 仅当持有者是自己时续期（get + pexpire 非原子，故用 Lua）
     */
    private static final DefaultRedisScript<Long> RENEW_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then "
                    + "return redis.call('pexpire', KEYS[1], ARGV[2]) else return 0 end",
            Long.class);

    /**
     * 仅当持有者是自己时释放（避免把别人的租约删掉）
     */
    private static final DefaultRedisScript<Long> RELEASE_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then "
                    + "return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    /**
     * 已解析到的 Redis 模板缓存。
     *
     * <p>必须缓存：优雅关闭时 Spring 容器正在拆（Hikari、同步服等都已在 shutdown hook 里停掉），
     * 此时再经 {@link SpringBeanUtils} 查找模板会失败，导致 {@code release} 删不掉租约键，
     * 只能等 TTL 自然过期（表现为"优雅重启后有一个 ≤租约时长的派发空窗"）。</p>
     */
    private volatile StringRedisTemplate cachedTemplate;

    /**
     * 为无参 SPI 创建选主实现，首次使用时按原契约解析容器模板。
     */
    public RedisLeaderElectionResolver() {
    }

    /**
     * 借用宿主明确提供的模板，不负责创建或关闭连接。
     *
     * @param template 宿主唯一的 Redis 模板
     */
    public RedisLeaderElectionResolver(StringRedisTemplate template) {
        this.cachedTemplate = Objects.requireNonNull(template, "Redis template must not be null");
    }

    /**
     * 解析 Redis 模板（首次成功后缓存；不可用时返回 null，由调用方按"未抢到"处理）。
     *
     * @return Redis 模板，或 null
     */
    private StringRedisTemplate redis() {
        StringRedisTemplate cached = cachedTemplate;
        if (cached != null) {
            return cached;
        }
        try {
            ApplicationContext context = SpringBeanUtils.getApplicationContextOrNull();
            StringRedisTemplate template = context == null ? null
                    : SpringBeanUtils.getBean(context, StringRedisTemplate.class, null);
            if (template != null) {
                cachedTemplate = template;
            }
            return template;
        } catch (Exception ex) {
            log.warn("[job] 取 Redis 模板失败 cause={}", ex.getMessage());
            return null;
        }
    }

    @Override
    /**
     * 抢租约：{@code SET key nodeId NX PX leaseMs}；已持有者视为续约。
     *
     * @param group        命名空间
     * @param nodeId       节点标识
     * @param leaseSeconds 租约时长（秒）
     * @return 抢到或续约成功返回 true
     */
    public boolean tryAcquire(String group, String nodeId, int leaseSeconds) {
        StringRedisTemplate template = redis();
        if (template == null) {
            return false;
        }
        String key = KEY_PREFIX + group;
        try {
            Boolean acquired = template.opsForValue()
                    .setIfAbsent(key, nodeId, Duration.ofSeconds(leaseSeconds));
            if (Boolean.TRUE.equals(acquired)) {
                log.info("[job] 抢占 Leader 成功 (Redis) group={} nodeId={} lease={}s",
                        group, nodeId, leaseSeconds);
                return true;
            }
            if (nodeId.equals(template.opsForValue().get(key))) {
                return renew(group, nodeId, leaseSeconds);
            }
            return false;
        } catch (Exception ex) {
            log.warn("[job] Redis 抢占 Leader 异常 group={} nodeId={} cause={}",
                    group, nodeId, ex.getMessage());
            return false;
        }
    }

    /**
     * 续约：仅当自己仍是持有者时推进 TTL。
     *
     * @param group        命名空间
     * @param nodeId       节点标识
     * @param leaseSeconds 租约时长（秒）
     * @return 续约成功返回 true
     */
    public boolean renew(String group, String nodeId, int leaseSeconds) {
        StringRedisTemplate template = redis();
        if (template == null) {
            return false;
        }
        try {
            Long rows = template.execute(RENEW_SCRIPT, List.of(KEY_PREFIX + group),
                    nodeId, String.valueOf(leaseSeconds * 1000L));
            return rows != null && rows > 0L;
        } catch (Exception ex) {
            log.warn("[job] Redis 续约异常 group={} nodeId={} cause={}",
                    group, nodeId, ex.getMessage());
            return false;
        }
    }

    @Override
    /**
     * 释放：仅当自己仍是持有者时删除键。
     *
     * @param group  命名空间
     * @param nodeId 节点标识
     */
    public void release(String group, String nodeId) {
        StringRedisTemplate template = redis();
        if (template == null) {
            return;
        }
        try {
            template.execute(RELEASE_SCRIPT, List.of(KEY_PREFIX + group), nodeId);
        } catch (Exception ex) {
            log.warn("[job] Redis 释放异常 group={} nodeId={} cause={}",
                    group, nodeId, ex.getMessage());
        }
    }
}
