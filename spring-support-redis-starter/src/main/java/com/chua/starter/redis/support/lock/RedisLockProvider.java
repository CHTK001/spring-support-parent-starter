package com.chua.starter.redis.support.lock;

import com.chua.common.support.concurrent.lock.AbstractLockProvider;
import com.chua.common.support.concurrent.lock.LockSetting;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.concurrent.TimeUnit;

/**
 * Redis（Redisson）锁提供者，SPI 名 {@code redis}。
 *
 * <p><b>为什么需要它。</b>utils 的 {@code LockFlow} 在按名取不到实现时会<b>静默回落</b>
 * {@code ObjectLockProvider}（单 JVM 互斥）。分布式部署下这等于「每个节点各加本地锁」，
 * 签到 / 打卡仍会重复执行——所以必须提供真正的 redis 实现，并在不可用时<b>显式失败</b>，
 * 而不是悄悄降级。</p>
 *
 * <p><b>SPI 条件怎么表达。</b>SPI 实例由 {@code ServiceProvider} 直接构造，拿不到 Spring 容器，
 * 因此 Redisson 客户端经 {@link #bind(RedissonClient)} 由本模块的自动配置在
 * 「容器里确实有 {@code RedissonClient}」时才登记（无 Redisson 时不登记，{@link #available()}
 * 恒 false）。取用方据此判定：不可用即报可读错误，不做对象锁兜底。</p>
 *
 * <p>锁名取 {@link LockSetting#getName()}（幂等键），多业务互不干扰。</p>
 *
 * @since 4.0.0.51
 */
public class RedisLockProvider extends AbstractLockProvider {

    /** 锁名前缀：与幂等键区分，避免与业务自己创建的 Redisson 锁撞名 */
    private static final String LOCK_PREFIX = "chua:lock:";

    /** 由本模块自动配置在存在 RedissonClient 时登记；为 null 表示当前进程没有 redis 锁能力 */
    private static volatile RedissonClient redissonClient;

    /** 当前锁名（由 configure 注入幂等键） */
    private String name = "default";

    /** 本次持有的 Redisson 锁；未持有时为 null */
    private RLock held;

    /**
     * 登记 Redisson 客户端（仅由 {@code LockTemplateConfiguration} 在有该 Bean 时调用）。
     *
     * @param client Redisson 客户端，null 表示解除登记
     */
    public static void bind(RedissonClient client) {
        redissonClient = client;
    }

    /**
     * 当前进程是否具备 redis 锁能力。
     *
     * @return true 表示已登记 Redisson 客户端
     */
    public static boolean available() {
        return redissonClient != null;
    }

    @Override
    public void configure(LockSetting setting) {
        if (setting != null && setting.getName() != null && !setting.getName().isBlank()) {
            this.name = setting.getName();
        }
    }

    @Override
    protected boolean doTryLock(int timeout, TimeUnit timeUnit) {
        RLock lock = lockOf();
        try {
            boolean locked = lock.tryLock(timeout, timeUnit);
            if (locked) {
                held = lock;
            }
            return locked;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    protected void doUnlock() {
        RLock lock = held;
        held = null;
        if (lock != null && lock.isHeldByCurrentThread()) {
            lock.unlock();
        }
    }

    @Override
    protected String doGetName() {
        return name;
    }

    @Override
    protected String doGetType() {
        return "redis";
    }

    /**
     * 取当前锁实例；未登记 Redisson 时显式失败。
     *
     * <p>这里刻意抛异常而不是回落对象锁：静默降级会让分布式部署的幂等「看起来生效、实际不生效」。</p>
     */
    private RLock lockOf() {
        RedissonClient client = redissonClient;
        if (client == null) {
            throw new IllegalStateException(
                    "redis 锁不可用：宿主未装配 RedissonClient（请引入 spring-support-redis-starter 并配置 redis），"
                            + "已拒绝降级为本地对象锁以免分布式幂等失效");
        }
        return client.getLock(LOCK_PREFIX + name);
    }
}
