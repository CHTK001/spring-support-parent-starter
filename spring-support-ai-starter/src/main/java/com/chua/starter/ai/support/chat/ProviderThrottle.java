package com.chua.starter.ai.support.chat;

import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * 供应商每分钟请求数闸门；并发由账号模块装配的客户端边界统一负责。
 *
 * <p>配置由 {@link ModelClientResolver#throttleOf(String)} 解析后传入：同步落库的
 * {@code extra.provider_limits.declared} 优先，其次 {@code extra.limits_manual}，
 * 最后回退到供应商表单的 {@code extra.max_concurrency} / {@code extra.requests_per_minute}；
 * 缺省或 ≤0 表示不限制，此时 {@link #tryAcquireRpm} 直接放行。</p>
 *
 * <p>时间窗按「供应商」维度共享：同一供应商下的所有 Key 共用一份配额。
 * 拿不到许可时最多等待 {@code waitMillis}，超时返回 {@code null}，由调用方
 * 回「供应商繁忙」而不是无限挂住请求。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public final class ProviderThrottle {

    /**
     * 每分钟请求时间窗（毫秒时间戳，队头最旧）
     */
    private static final Map<String, Deque<Long>> WINDOW = new ConcurrentHashMap<>(16);

    private static final long WINDOW_MILLIS = 60_000L;

    private ProviderThrottle() {
    }

    /**
     * 申请一个供应商许可。
     *
     * @param providerId     供应商 ID（为空表示不做限流）
     * @param rpm            每分钟请求数（≤0 不限制）
     * @param waitMillis     拿不到许可时最多等待多久
     * @return 是否在有界时间内取得本分钟配额，无需生命周期租约
     */
    public static boolean tryAcquireRpm(String providerId, int rpm, long waitMillis) {
        if (providerId == null || rpm <= 0) {
            return true;
        }
        long deadline = System.currentTimeMillis() + Math.max(0L, waitMillis);
        Deque<Long> stamps = rpm > 0 ? WINDOW.computeIfAbsent(providerId, key -> new ConcurrentLinkedDeque<>()) : null;
        while (true) {
            long now = System.currentTimeMillis();
            if (stamps != null) {
                synchronized (stamps) {
                    prune(stamps, now);
                    if (stamps.size() >= rpm) {
                        if (now >= deadline) {
                            return false;
                        }
                        try {
                            Thread.sleep(100L);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return false;
                        }
                        continue;
                    }
                    stamps.addLast(now);
                }
            }
            return true;
        }
    }

    /**
     * 丢弃时间窗里超过一分钟的请求记录。
     *
     * @param stamps 时间戳队列
     * @param now    当前时间
     */
    private static void prune(Deque<Long> stamps, long now) {
        while (!stamps.isEmpty() && now - stamps.peekFirst() > WINDOW_MILLIS) {
            stamps.pollFirst();
        }
    }
}
