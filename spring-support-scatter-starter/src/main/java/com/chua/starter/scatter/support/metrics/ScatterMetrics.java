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
     * 全局统计的重置点：本实例创建时刻（毫秒），重置后归零。全局计数与统计时刻同源。
     */
    private volatile long resetAtMillis = System.currentTimeMillis();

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
     * 流式交付次数（响应头已交付的转发，含中途断流）。
     */
    private final LongAdder streamed = new LongAdder();

    /**
     * 流式中途断流次数（响应头已交付后读取失败，不再重试其它实例）。
     */
    private final LongAdder streamBroken = new LongAdder();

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
     * 按对端 serverId 拆分的转发统计（本节点视角，转发/失败均记录；含自节点转发前的调用记录）。
     */
    private final Map<String, PeerStats> peers = new ConcurrentHashMap<>();

    /**
     * 分钟分桶时序（最近 {@value #SERIES_MINUTES} 分钟的转发/失败/跳过/本地计数）。
     *
     * <p>每分钟一个桶，按 {@code minuteEpoch} 回绕覆盖；桶内计数与全局计数同源累加，
     * 供 {@code GET /scatter/status} 的 {@code forward.series} 画趋势图用。</p>
     */
    private final MinuteBucket[] buckets = new MinuteBucket[SERIES_MINUTES];

    /**
     * 时序桶数（分钟）。
     */
    private static final int SERIES_MINUTES = 60;

    /**
     * 桶初始化标志（懒初始化到当前分钟）。
     */
    private volatile boolean bucketsReady;

    /**
     * 记录一次本地放行。
     */
    public void recordLocal() {
        local.increment();
        currentBucket().local.increment();
    }

    /**
     * 记录一次转发成功。
     *
     * @param latencyMillis 转发耗时（毫秒）
     */
    public void recordForwarded(long latencyMillis) {
        forwarded.increment();
        currentBucket().forwarded.increment();
        recordLatency(latencyMillis);
    }

    /**
     * 记录一次转发成功（带对端标识）。
     *
     * @param serverId      对端实例标识（为空只记全局）
     * @param latencyMillis 转发耗时（毫秒）
     */
    public void recordForwarded(String serverId, long latencyMillis) {
        recordForwarded(latencyMillis);
        if (serverId != null && !serverId.isBlank()) {
            PeerStats peer = peers.computeIfAbsent(serverId, key -> new PeerStats());
            peer.forwarded.increment();
            peer.latencyTotal.addAndGet(Math.max(0L, latencyMillis));
            peer.samples.incrementAndGet();
        }
    }

    /**
     * 记录一次转发失败。
     *
     * @param latencyMillis 失败前耗时（毫秒）
     */
    public void recordFailed(long latencyMillis) {
        failed.increment();
        currentBucket().failed.increment();
        recordLatency(latencyMillis);
    }

    /**
     * 记录一次转发失败（带对端标识）。
     *
     * @param serverId      对端实例标识（为空只记全局）
     * @param latencyMillis 失败前耗时（毫秒）
     */
    public void recordFailed(String serverId, long latencyMillis) {
        recordFailed(latencyMillis);
        recordPeerFailure(serverId, latencyMillis);
    }

    /**
     * 只记录按对端拆分的失败统计（不影响全局计数与时延样本）。
     *
     * @param serverId      对端实例标识（为空跳过）
     * @param latencyMillis 失败前耗时（毫秒）
     */
    public void recordPeerFailure(String serverId, long latencyMillis) {
        if (serverId != null && !serverId.isBlank()) {
            PeerStats peer = peers.computeIfAbsent(serverId, key -> new PeerStats());
            peer.failed.increment();
            peer.latencyTotal.addAndGet(Math.max(0L, latencyMillis));
            peer.samples.incrementAndGet();
        }
    }

    /**
     * 记录一次重试尝试（故障转移）。
     */
    public void recordRetried() {
        retried.increment();
    }

    /**
     * 记录一次流式交付（响应头已交付下游，含后续中途断流）。
     */
    public void recordStreamed() {
        streamed.increment();
    }

    /**
     * 记录一次流式中途断流（响应头已交付后读取失败）。
     */
    public void recordStreamBroken() {
        streamBroken.increment();
    }

    /**
     * 记录一次跳过（未参与转发）。
     *
     * @param reason 跳过原因（marker / websocket / sse / async / multipart / body-too-large / circuit-open）
     */
    public void recordSkipped(String reason) {
        skipped.computeIfAbsent(normalizeReason(reason), k -> new LongAdder()).increment();
        currentBucket().skipped.increment();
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
        Map<String, PeerView> peerViews = new LinkedHashMap<>();
        peers.forEach((serverId, peer) -> {
            long forwardedCount = peer.forwarded.sum();
            long failedCount = peer.failed.sum();
            long attempts = forwardedCount + failedCount;
            long samples = peer.samples.get();
            peerViews.put(serverId, new PeerView(serverId, forwardedCount, failedCount,
                    peer.latencyTotal.get(), samples,
                    attempts == 0 ? 0D : (double) failedCount / attempts));
        });
        return new ForwardStats(local.sum(), forwarded.sum(), failed.sum(), retried.sum(), streamed.sum(),
                streamBroken.sum(), skippedTotal,
                skippedByReason, percentile95Millis(), averageLatencyMillis(), latencySamples.get(),
                peerViews, resetAtMillis, seriesSnapshot());
    }

    /**
     * 当前分钟桶（懒初始化；跨分钟时旧桶自然轮换，计数不迁移）。
     *
     * @return 当前分钟桶
     */
    private MinuteBucket currentBucket() {
        long minute = System.currentTimeMillis() / 60_000L;
        int idx = (int) (minute % SERIES_MINUTES);
        MinuteBucket bucket = buckets[idx];
        if (bucket == null || bucket.minuteEpoch.get() != minute) {
            synchronized (this) {
                bucket = buckets[idx];
                if (bucket == null || bucket.minuteEpoch.get() != minute) {
                    bucket = new MinuteBucket(minute);
                    buckets[idx] = bucket;
                    bucketsReady = true;
                }
            }
        }
        return bucket;
    }

    /**
     * 最近 {@value #SERIES_MINUTES} 分钟时序快照（含空桶补零，按时间升序）。
     *
     * @return 分钟桶列表（每项含桶起始毫秒与四类计数）
     */
    public java.util.List<MinuteView> seriesSnapshot() {
        long nowMinute = System.currentTimeMillis() / 60_000L;
        java.util.List<MinuteView> out = new java.util.ArrayList<>(SERIES_MINUTES);
        for (long minute = nowMinute - SERIES_MINUTES + 1; minute <= nowMinute; minute++) {
            int idx = (int) (minute % SERIES_MINUTES);
            MinuteBucket bucket = buckets[idx];
            if (bucket != null && bucket.minuteEpoch.get() == minute) {
                out.add(new MinuteView(minute * 60_000L, bucket.forwarded.sum(), bucket.failed.sum(),
                        bucket.skipped.sum(), bucket.local.sum()));
            } else {
                out.add(new MinuteView(minute * 60_000L, 0L, 0L, 0L, 0L));
            }
        }
        return out;
    }

    /**
     * 重置统计（全局与按对端拆分计数归零，重置点回到当前时刻；时序桶一并清零）。
     */
    public void reset() {
        local.reset();
        forwarded.reset();
        failed.reset();
        retried.reset();
        streamed.reset();
        streamBroken.reset();
        skipped.clear();
        peers.clear();
        latencyTotalMillis.set(0L);
        latencySamples.set(0L);
        latencyCursor.set(0);
        Arrays.fill(latencies, 0L);
        synchronized (this) {
            Arrays.fill(buckets, null);
            bucketsReady = false;
        }
        resetAtMillis = System.currentTimeMillis();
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
     * @param streamed           流式交付次数（响应头已交付的转发）
     * @param streamBroken       流式中途断流次数
     * @param skipped            跳过总次数
     * @param skippedByReason    按原因分类的跳过次数（防御性拷贝，不可变）
     * @param p95LatencyMillis   p95 时延（毫秒）
     * @param avgLatencyMillis   平均时延（毫秒）
     * @param latencySamples     时延样本总数
     * @param peers              按对端拆分的转发统计（防御性拷贝，不可变）
     * @param resetAtMillis      统计重置点（本实例创建或最近一次重置的时刻，毫秒）
     * @param series             最近 60 分钟分桶时序（升序，含空桶补零）
     */
    public record ForwardStats(long local, long forwarded, long failed, long retried, long streamed,
                               long streamBroken, long skipped,
                               Map<String, Long> skippedByReason, long p95LatencyMillis,
                               long avgLatencyMillis, long latencySamples,
                               Map<String, PeerView> peers, long resetAtMillis,
                               java.util.List<MinuteView> series) {

        /**
         * 紧凑构造器：防御性拷贝，保证快照不可变。
         */
        public ForwardStats {
            skippedByReason = skippedByReason == null ? Map.of() : Map.copyOf(skippedByReason);
            peers = peers == null ? Map.of() : Map.copyOf(peers);
            series = series == null ? java.util.List.of() : java.util.List.copyOf(series);
        }

        /**
         * 兼容构造（无时序）。
         *
         * @param local            本地放行次数
         * @param forwarded        转发成功次数
         * @param failed           转发失败次数
         * @param retried          故障转移重试次数
         * @param skipped          跳过总次数
         * @param skippedByReason  按原因分类的跳过次数
         * @param p95LatencyMillis p95 时延（毫秒）
         * @param avgLatencyMillis 平均时延（毫秒）
         * @param latencySamples   时延样本总数
         * @param peers            按对端拆分的转发统计
         * @param resetAtMillis    统计重置点（毫秒）
         */
        public ForwardStats(long local, long forwarded, long failed, long retried, long skipped,
                            Map<String, Long> skippedByReason, long p95LatencyMillis,
                            long avgLatencyMillis, long latencySamples,
                            Map<String, PeerView> peers, long resetAtMillis) {
            this(local, forwarded, failed, retried, 0L, 0L, skipped, skippedByReason, p95LatencyMillis,
                    avgLatencyMillis, latencySamples, peers, resetAtMillis, java.util.List.of());
        }
    }

    /**
     * 分钟时序桶快照。
     *
     * @param minuteStartMillis 桶起始时刻（毫秒，整分钟对齐）
     * @param forwarded         该分钟转发成功数
     * @param failed            该分钟转发失败数
     * @param skipped           该分钟跳过数
     * @param local             该分钟本地放行数
     */
    public record MinuteView(long minuteStartMillis, long forwarded, long failed, long skipped, long local) {
    }

    /**
     * 分钟桶内部计数器。
     */
    private static final class MinuteBucket {
        private final AtomicLong minuteEpoch;
        private final LongAdder forwarded = new LongAdder();
        private final LongAdder failed = new LongAdder();
        private final LongAdder skipped = new LongAdder();
        private final LongAdder local = new LongAdder();

        private MinuteBucket(long minuteEpoch) {
            this.minuteEpoch = new AtomicLong(minuteEpoch);
        }
    }

    /**
     * 按对端拆分的转发统计快照。
     *
     * @param serverId        对端实例标识
     * @param forwarded       转发成功次数
     * @param failed          转发失败次数
     * @param latencyTotalMs  成功与失败样本的累计时延（毫秒）
     * @param samples         时延样本数
     * @param failureRate     失败率（0~1，无样本为 0）
     */
    public record PeerView(String serverId, long forwarded, long failed, long latencyTotalMs,
                           long samples, double failureRate) {

        /**
         * 平均时延（毫秒，无样本为 0）。
         *
         * @return 平均时延
         */
        public double avgLatencyMillis() {
            return samples == 0 ? 0D : (double) latencyTotalMs / samples;
        }
    }

    /**
     * 按对端拆分的内部计数器（线程安全）。
     */
    private static final class PeerStats {
        private final LongAdder forwarded = new LongAdder();
        private final LongAdder failed = new LongAdder();
        private final AtomicLong latencyTotal = new AtomicLong();
        private final AtomicLong samples = new AtomicLong();
    }
}
