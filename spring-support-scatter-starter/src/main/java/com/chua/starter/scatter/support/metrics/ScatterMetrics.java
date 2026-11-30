package com.chua.starter.scatter.support.metrics;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * self-balance 转发统计（本节点视角，线程安全）。
 *
 * <p>统计 self-balance Filter 的请求去向：本地放行、转发成功、转发失败，以及命中跳过条件的分类计数；
 * 同时用固定容量环形缓冲估算转发时延的 p95 与平均值。数据由
 * {@code ScatterManagementController} 的 {@code GET /scatter/status} 暴露，供服务发现控制台展示。</p>
 *
 * <p>时延样本容量固定为 {@value #LATENCY_SAMPLES}，超出后环形覆盖——p95 是最近窗口的估算值，
 * 用于观察趋势而非精确计量。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class ScatterMetrics {

    /**
     * 最近转发时延样本容量（环形覆盖）。
     */
    private static final int LATENCY_SAMPLES = 256;

    /**
     * 本地放行计数。
     */
    private final LongAdder local = new LongAdder();

    /**
     * 转发成功计数。
     */
    private final LongAdder forwarded = new LongAdder();

    /**
     * 转发失败计数（响应未提交、回落本地处理）。
     */
    private final LongAdder failed = new LongAdder();

    /**
     * 故障转移重试次数（首次之外的尝试）。
     */
    private final LongAdder retried = new LongAdder();

    /**
     * 命中跳过条件的分类计数（key=reason）。
     */
    private final Map<String, LongAdder> skipped = new ConcurrentHashMap<>();

    /**
     * 最近时延样本（毫秒）。
     */
    private final long[] latencies = new long[LATENCY_SAMPLES];

    /**
     * 环形写游标。
     */
    private final AtomicInteger latencyCursor = new AtomicInteger();

    /**
     * 时延累计值（毫秒）。
     */
    private final AtomicLong latencyTotalMillis = new AtomicLong();

    /**
     * 时延样本总数。
     */
    private final AtomicLong latencySamples = new AtomicLong();

    /**
     * 记录一次本地放行。
     */
    public void recordLocal() {
        local.increment();
    }

    /**
     * 记录一次转发成功。
     *
     * @param latencyMillis 转发耗时（毫秒）
     */
    public void recordForwarded(long latencyMillis) {
        forwarded.increment();
        recordLatency(latencyMillis);
    }

    /**
     * 记录一次转发失败。
     *
     * @param latencyMillis 失败前耗时（毫秒）
     */
    public void recordFailed(long latencyMillis) {
        failed.increment();
        recordLatency(latencyMillis);
    }

    /**
     * 记录一次重试尝试（故障转移）。
     */
    public void recordRetried() {
        retried.increment();
    }

    /**
     * 记录一次跳过（未参与转发）。
     *
     * @param reason 跳过原因（marker / websocket / sse / async / multipart / body-too-large / circuit-open）
     */
    public void recordSkipped(String reason) {
        skipped.computeIfAbsent(normalizeReason(reason), k -> new LongAdder()).increment();
    }

    /**
     * 生成当前统计快照。
     *
     * @return 转发统计快照
     */
    public ForwardStats snapshot() {
        long skippedTotal = skipped.values().stream().mapToLong(LongAdder::sum).sum();
        Map<String, Long> skippedByReason = new LinkedHashMap<>();
        skipped.forEach((reason, counter) -> skippedByReason.put(reason, counter.sum()));
        return new ForwardStats(local.sum(), forwarded.sum(), failed.sum(), retried.sum(), skippedTotal,
                skippedByReason, percentile95Millis(), averageLatencyMillis(), latencySamples.get());
    }

    /**
     * 记录一次时延样本。
     *
     * @param latencyMillis 时延（毫秒，负值按 0 处理）
     */
    private void recordLatency(long latencyMillis) {
        long sample = Math.max(0L, latencyMillis);
        latencies[latencyCursor.getAndUpdate(i -> (i + 1) % LATENCY_SAMPLES)] = sample;
        latencyTotalMillis.addAndGet(sample);
        latencySamples.incrementAndGet();
    }

    /**
     * 计算最近样本窗口的 p95 时延。
     *
     * @return p95 时延（毫秒）；无样本返回 0
     */
    private long percentile95Millis() {
        int sampleCount = (int) Math.min(LATENCY_SAMPLES, latencySamples.get());
        if (sampleCount == 0) {
            return 0;
        }
        long[] copy = new long[sampleCount];
        int start = Math.floorMod(latencyCursor.get() - sampleCount, LATENCY_SAMPLES);
        for (int i = 0; i < sampleCount; i++) {
            copy[i] = latencies[(start + i) % LATENCY_SAMPLES];
        }
        Arrays.sort(copy);
        int index = (int) Math.ceil(sampleCount * 0.95D) - 1;
        return copy[Math.max(0, Math.min(index, sampleCount - 1))];
    }

    /**
     * 计算全部时延样本的平均值。
     *
     * @return 平均时延（毫秒）；无样本返回 0
     */
    private long averageLatencyMillis() {
        long samples = latencySamples.get();
        return samples == 0 ? 0 : latencyTotalMillis.get() / samples;
    }

    /**
     * 归一化跳过原因，空值统一记为 {@code unknown}。
     *
     * @param reason 原始原因
     * @return 归一化后的原因
     */
    private static String normalizeReason(String reason) {
        return reason == null || reason.isBlank() ? "unknown" : reason;
    }

    /**
     * 转发统计快照（不可变）。
     *
     * @param local              本地放行次数
     * @param forwarded          转发成功次数
     * @param failed             转发失败次数
     * @param retried            故障转移重试次数
     * @param skipped            跳过总次数
     * @param skippedByReason    按原因分类的跳过次数（防御性拷贝，不可变）
     * @param p95LatencyMillis   p95 时延（毫秒）
     * @param avgLatencyMillis   平均时延（毫秒）
     * @param latencySamples     时延样本总数
     */
    public record ForwardStats(long local, long forwarded, long failed, long retried, long skipped,
                               Map<String, Long> skippedByReason, long p95LatencyMillis,
                               long avgLatencyMillis, long latencySamples) {

        /**
         * 紧凑构造器：防御性拷贝，保证快照不可变。
         */
        public ForwardStats {
            skippedByReason = skippedByReason == null ? Map.of() : Map.copyOf(skippedByReason);
        }
    }
}
