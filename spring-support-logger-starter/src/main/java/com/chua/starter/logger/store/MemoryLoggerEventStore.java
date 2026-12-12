package com.chua.starter.logger.store;

import com.chua.starter.logger.event.LoggerEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import com.chua.common.support.utils.CollectionUtils;
import com.chua.common.support.utils.StringUtils;

/**
 * 有界内存日志存储（engine=memory）：开发、联调与单机验证用。
 *
 * <p>超出容量丢最旧事件；游标为事件单调序号，分页稳定。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class MemoryLoggerEventStore implements LoggerEventStore {

    private final int capacity;
    private final ArrayDeque<Entry> deque;
    private final AtomicLong seqGen = new AtomicLong();

    /**
     * @param capacity 最大保留条数
     */
    public MemoryLoggerEventStore(int capacity) {
        this.capacity = Math.max(1000, capacity);
        this.deque = new ArrayDeque<>(this.capacity);
    }

    @Override
    public void append(List<LoggerEvent> events) {
        if (CollectionUtils.isEmpty(events)) {
            return;
        }
        synchronized (deque) {
            for (LoggerEvent event : events) {
                deque.addLast(new Entry(seqGen.incrementAndGet(), event));
            }
            while (deque.size() > capacity) {
                deque.pollFirst();
            }
        }
    }

    @Override
    public LoggerPage query(String app, String instance, String level, String keyword, String traceId,
                            String loggerName, Boolean hasTrace,
                            Long start, Long end, String cursor, int limit) {
        // 保留既有 query 的游标语义；扩展过滤只叠加在 match 上，不改变分页顺序
        List<Entry> snapshot = snapshot();
        long cursorSeq = parseCursor(cursor);
        Set<String> levels = levels(level);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase();

        List<LoggerEvent> matched = new ArrayList<>();
        long lastSeq = 0L;
        for (Entry entry : snapshot) {
            if (entry.seq <= cursorSeq || !match(entry.event, app, instance, levels, kw, traceId,
                    loggerName, hasTrace, start, end)) {
                continue;
            }
            if (matched.size() >= limit) {
                break;
            }
            matched.add(entry.event);
            lastSeq = entry.seq;
        }
        final long lastSeqValue = lastSeq;
        boolean hasMore = matched.size() >= limit && snapshot.stream().anyMatch(e ->
                e.seq > lastSeqValue && match(e.event, app, instance, levels, kw, traceId,
                        loggerName, hasTrace, start, end));
        return new LoggerPage(matched, hasMore ? String.valueOf(lastSeq) : "");
    }

    @Override
    public LoggerPage query(String app, String instance, String level, String keyword, String traceId,
                            Long start, Long end, String cursor, int limit) {
        List<Entry> snapshot = snapshot();
        long cursorSeq = parseCursor(cursor);
        Set<String> levels = levels(level);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase();

        List<LoggerEvent> matched = new ArrayList<>();
        long lastSeq = 0L;
        for (Entry entry : snapshot) {
            if (entry.seq <= cursorSeq || !match(entry.event, app, instance, levels, kw, traceId, start, end)) {
                continue;
            }
            if (matched.size() >= limit) {
                break;
            }
            matched.add(entry.event);
            lastSeq = entry.seq;
        }
        final long lastSeqValue = lastSeq;
        boolean hasMore = matched.size() >= limit && snapshot.stream().anyMatch(e ->
                e.seq > lastSeqValue && match(e.event, app, instance, levels, kw, traceId, start, end));
        return new LoggerPage(matched, hasMore ? String.valueOf(lastSeq) : "");
    }

    @Override
    public List<Map<String, Object>> traces(String app, int limit) {
        List<Entry> snapshot = snapshot();
        List<LoggerEvent> events = new ArrayList<>(snapshot.size());
        for (Entry entry : snapshot) {
            events.add(entry.event);
        }
        return summarizeTraces(events, app, limit);
    }

    @Override
    public List<Map<String, Object>> traces(String app, int limit, String provider,
                                            boolean errorOnly, Long start, Long end) {
        List<Map<String, Object>> all = traces(app, limit);
        return filterTraceRows(all, provider, errorOnly, start, end);
    }

    @Override
    public Map<String, Object> statsWithTraceCoverage(String app, String instance) {
        List<Entry> snapshot = snapshot();
        List<LoggerEvent> filtered = new ArrayList<>();
        for (Entry entry : snapshot) {
            if (match(entry.event, app, instance, null, "", null, null, null)) {
                filtered.add(entry.event);
            }
        }
        Map<String, Object> result = StatsCalculator.compute(filtered, null);
        result.put("traceCoverage", traceCoverageOf(filtered));
        return result;
    }

    /** 链路覆盖统计：有效标识（OTel 优先）命中数与来源拆分；归一化空标识不计入 */
    static Map<String, Object> traceCoverageOf(List<LoggerEvent> events) {
        long otel = 0L;
        long skywalking = 0L;
        long logger = 0L;
        for (LoggerEvent event : events) {
            String provider = traceProviderOf(event);
            if ("opentelemetry".equals(provider)) {
                otel++;
            } else if ("skywalking".equals(provider)) {
                skywalking++;
            } else if ("logger".equals(provider)) {
                logger++;
            }
        }
        long traced = otel + skywalking + logger;
        Map<String, Object> coverage = new LinkedHashMap<>();
        coverage.put("total", (long) events.size());
        coverage.put("traced", traced);
        coverage.put("opentelemetry", otel);
        coverage.put("skywalking", skywalking);
        coverage.put("logger", logger);
        coverage.put("ratio", events.isEmpty() ? 0.0 : Math.round(traced * 1000.0 / events.size()) / 1000.0);
        return coverage;
    }

    /** 事件链路来源（与 effectiveTraceId 同口径）：OTel > SkyWalking > Logger；无标识返回空串 */
    static String traceProviderOf(LoggerEvent event) {
        if (event == null) {
            return "";
        }
        if (event.getOtelTraceId() != null && !event.getOtelTraceId().isBlank()) {
            return "opentelemetry";
        }
        if (event.getSkywalkingTraceId() != null && !event.getSkywalkingTraceId().isBlank()) {
            return "skywalking";
        }
        if (event.getTraceId() != null && !event.getTraceId().isBlank()) {
            return "logger";
        }
        return "";
    }

    /** 摘要行过滤（内存/KV 共用）：来源、错误、时间窗；时间窗按摘要起止区间命中 */
    static List<Map<String, Object>> filterTraceRows(List<Map<String, Object>> rows, String provider,
                                                     boolean errorOnly, Long start, Long end) {
        String expected = provider == null ? "" : provider.trim().toLowerCase();
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (!expected.isEmpty() && !expected.equals(String.valueOf(row.get("traceProvider")).toLowerCase())) {
                continue;
            }
            if (errorOnly && !(row.get("errorCount") instanceof Number count && count.longValue() > 0L)) {
                continue;
            }
            long firstTs = row.get("firstTs") instanceof Number value ? value.longValue() : 0L;
            long lastTs = row.get("lastTs") instanceof Number value ? value.longValue() : firstTs;
            if (start != null && lastTs < start) {
                continue;
            }
            if (end != null && firstTs > end) {
                continue;
            }
            result.add(row);
        }
        return result;
    }

    @Override
    public Map<String, Object> stats(String app, String instance) {
        List<Entry> snapshot = snapshot();
        List<LoggerEvent> filtered = new ArrayList<>();
        for (Entry entry : snapshot) {
            if (match(entry.event, app, instance, null, "", null, null, null)) {
                filtered.add(entry.event);
            }
        }
        return StatsCalculator.compute(filtered, null);
    }

    @Override
    public List<Map<String, Object>> apps() {
        List<Entry> snapshot = snapshot();
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (Entry entry : snapshot) {
            LoggerEvent e = entry.event;
            String key = e.getApp() + "|" + e.getInstance();
            Map<String, Object> row = result.computeIfAbsent(key, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("app", e.getApp());
                m.put("instance", e.getInstance());
                m.put("host", hostOf(e.getInstance()));
                m.put("lastSeen", 0L);
                m.put("eventCount", 0L);
                m.put("errorCount", 0L);
                return m;
            });
            row.put("lastSeen", Math.max((Long) row.get("lastSeen"), e.getTs()));
            row.put("eventCount", (Long) row.get("eventCount") + 1);
            if ("ERROR".equalsIgnoreCase(e.getLevel())) {
                row.put("errorCount", (Long) row.get("errorCount") + 1);
            }
        }
        return new ArrayList<>(result.values());
    }

    @Override
    public int delete(String app, String instance, String level, Long before) {
        int removed = 0;
        synchronized (deque) {
            removed = deque.size();
            deque.removeIf(entry -> match(entry.event, app, instance, levels(level), "", null, null, before));
            removed -= deque.size();
        }
        return removed;
    }

    private List<Entry> snapshot() {
        synchronized (deque) {
            return new ArrayList<>(deque);
        }
    }

    /**
     * 事件是否命中过滤条件（null/空条件视为不过滤）；供 server 包的 SSE 订阅过滤复用
     */
    /** 扩展匹配：新增精确 Logger 与链路存在性过滤，其余语义与 {@link #match(LoggerEvent, String, String, Set, String, String, Long, Long)} 一致 */
    public static boolean match(LoggerEvent e, String app, String instance, Set<String> levels,
                                String keyword, String traceId, String loggerName, Boolean hasTrace,
                                Long start, Long end) {
        if (!match(e, app, instance, levels, keyword, traceId, start, end)) {
            return false;
        }
        if (loggerName != null && !loggerName.isBlank() && !loggerName.trim().equals(e.getLogger())) {
            return false;
        }
        if (hasTrace != null) {
            boolean traced = effectiveTraceId(e) != null && !effectiveTraceId(e).isBlank();
            if (traced != hasTrace) {
                return false;
            }
        }
        return true;
    }

    public static boolean match(LoggerEvent e, String app, String instance, Set<String> levels,
                                String keyword, String traceId, Long start, Long end) {
        if (app != null && !app.isBlank() && !app.equals(e.getApp())) {
            return false;
        }
        if (instance != null && !instance.isBlank() && !instance.equals(e.getInstance())) {
            return false;
        }
        if (CollectionUtils.isNotEmpty(levels) && !levels.contains(e.getLevel())) {
            return false;
        }
        if (StringUtils.isNotEmpty(keyword)) {
            String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
            String logger = e.getLogger() == null ? "" : e.getLogger().toLowerCase();
            if (!message.contains(keyword) && !logger.contains(keyword)) {
                return false;
            }
        }
        if (traceId != null && !traceId.isBlank() && !matchesTraceId(e, traceId)) {
            return false;
        }
        if (start != null && e.getTs() < start) {
            return false;
        }
        return end == null || e.getTs() <= end;
    }

    /**
     * 链表使用的 trace 标识：优先 OpenTelemetry 的 traceId（与 APM 侧 Span 同源），
     * 没有时回落到 Logger 自有的请求 traceId。
     *
     * @param e 事件
     * @return 可聚合的标识；都没有返回 null
     */
    static String effectiveTraceId(LoggerEvent e) {
        if (isOtelTraceId(e)) {
            return e.getOtelTraceId();
        }
        String traceId = e.getTraceId();
        return traceId == null || traceId.isBlank() ? null : traceId;
    }

    /**
     * 事件是否携带 OpenTelemetry traceId
     *
     * @param e 事件
     * @return 携带返回 true
     */
    static boolean isOtelTraceId(LoggerEvent e) {
        return e.getOtelTraceId() != null && !e.getOtelTraceId().isBlank();
    }

    /**
     * 按 trace 标识匹配事件：Logger 自有 traceId 与 OpenTelemetry traceId 任一命中即可，
     * 这样「日志视图查链路」时用 APM 侧 traceId 也能查到同一条链路的日志行。
     *
     * @param e       事件
     * @param traceId 待匹配的标识
     * @return 命中返回 true
     */
    static boolean matchesTraceId(LoggerEvent e, String traceId) {
        return traceId.equals(e.getTraceId()) || traceId.equals(e.getOtelTraceId());
    }

    /**
     * 按 traceId 聚合链路摘要（内存/KV 两个存储共用）；无 traceId 的事件不参与聚合
     */
    static List<Map<String, Object>> summarizeTraces(List<LoggerEvent> events, String app, int limit) {
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        for (LoggerEvent e : events) {
            accumulateTrace(grouped, e, app);
        }
        return finishTraces(grouped, limit);
    }

    /**
     * 单事件累积进链路聚合视图（内存/KV 两个存储共用）：
     * 无 traceId 的事件跳过；app 非空时只聚合该应用的事件。
     * 供全量列表聚合与 KV 存储的流式降序聚合复用，避免两套聚合逻辑。
     */
    static void accumulateTrace(Map<String, Map<String, Object>> grouped, LoggerEvent e, String app) {
        String traceId = effectiveTraceId(e);
        if (traceId == null) {
            return;
        }
        if (app != null && !app.isBlank() && !app.equals(e.getApp())) {
            return;
        }
        String provider = isOtelTraceId(e) ? "opentelemetry" : "logger";
        Map<String, Object> row = grouped.computeIfAbsent(traceId, k -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("traceId", traceId);
            m.put("traceProvider", provider);
            m.put("count", 0L);
            m.put("errorCount", 0L);
            m.put("firstTs", Long.MAX_VALUE);
            m.put("lastTs", 0L);
            m.put("requestDurationMs", null);
            m.put("apps", new LinkedHashSet<String>());
            m.put("instances", new LinkedHashSet<String>());
            return m;
        });
        row.put("count", (Long) row.get("count") + 1);
        if ("ERROR".equalsIgnoreCase(e.getLevel())) {
            row.put("errorCount", (Long) row.get("errorCount") + 1);
        }
        row.put("firstTs", Math.min((Long) row.get("firstTs"), e.getTs()));
        row.put("lastTs", Math.max((Long) row.get("lastTs"), e.getTs()));
        Map<String, String> mdc = e.getMdc();
        if (mdc != null && "response".equals(mdc.get("phase"))) {
            try {
                long durationMs = Long.parseLong(mdc.getOrDefault("durationMs", ""));
                if (durationMs >= 0L) {
                    row.put("requestDurationMs", durationMs);
                }
            } catch (NumberFormatException ignored) {
                // 兼容旧版或非浏览器阶段事件：继续用事件时间范围作为摘要耗时。
            }
        }
        ((Set<String>) row.get("apps")).add(String.valueOf(e.getApp()));
        ((Set<String>) row.get("instances")).add(String.valueOf(e.getInstance()));
    }

    /**
     * 收口链路聚合视图（内存/KV 两个存储共用）：补齐 durationMs、
     * 清理占位空值、按最近活动时间倒序排序并截取前 limit 条。
     */
    static List<Map<String, Object>> finishTraces(Map<String, Map<String, Object>> grouped, int limit) {
        List<Map<String, Object>> result = new ArrayList<>(grouped.values());
        for (Map<String, Object> row : result) {
            long firstTs = (Long) row.get("firstTs");
            long lastTs = (Long) row.get("lastTs");
            Long requestDurationMs = (Long) row.get("requestDurationMs");
            row.put("durationMs", requestDurationMs == null
                    ? Math.max(0L, lastTs - firstTs) : requestDurationMs);
            row.remove("requestDurationMs");
            ((Set<String>) row.get("apps")).remove("null");
            ((Set<String>) row.get("instances")).remove("null");
        }
        result.sort((a, b) -> Long.compare((Long) b.get("lastTs"), (Long) a.get("lastTs")));
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return result.size() > safeLimit ? new ArrayList<>(result.subList(0, safeLimit)) : result;
    }

    static Set<String> levels(String level) {
        if (level == null || level.isBlank()) {
            return null;
        }
        Set<String> result = new HashSet<>();
        for (String part : level.split(",")) {
            if (!part.isBlank()) {
                result.add(part.trim().toUpperCase());
            }
        }
        return result.isEmpty() ? null : result;
    }

    /**
     * 解析逗号分隔级别为集合（null/空返回 null）；供 server 包的 SSE 订阅过滤复用
     */
    public static Set<String> levelSet(String level) {
        return levels(level);
    }

    static long parseCursor(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(cursor.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    static String hostOf(String instance) {
        if (instance == null) {
            return "";
        }
        int at = instance.indexOf('@');
        return at >= 0 ? instance.substring(at + 1) : instance;
    }

    /**
     * 序号条目
     */
    private record Entry(long seq, LoggerEvent event) {
    }

    /**
     * 统计计算器：内存/KV 两个存储共用
     */
    static final class StatsCalculator {

        private StatsCalculator() {
        }

        /**
         * 基于事件列表计算统计；eps 曲线若传入（来自 SeriesEngine）则直接使用
         */
        static Map<String, Object> compute(List<LoggerEvent> events, List<List<Object>> eps) {
            Map<String, Object> result = new LinkedHashMap<>();
            Map<String, Long> levels = new HashMap<>();
            Map<String, Long> loggers = new HashMap<>();
            Set<String> apps = new HashSet<>();
            Set<String> instances = new HashSet<>();
            for (LoggerEvent e : events) {
                levels.merge(String.valueOf(e.getLevel()), 1L, Long::sum);
                loggers.merge(String.valueOf(e.getLogger()), 1L, Long::sum);
                apps.add(e.getApp());
                instances.add(e.getApp() + "|" + e.getInstance());
            }
            result.put("total", events.size());
            result.put("byLevel", levels);
            List<Map<String, Object>> topLoggers = new ArrayList<>();
            loggers.entrySet().stream()
                    .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                    .limit(10)
                    .forEach(en -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("logger", en.getKey());
                        m.put("count", en.getValue());
                        topLoggers.add(m);
                    });
            result.put("topLoggers", topLoggers);
            result.put("eps", eps == null ? epsOfLastHour(events) : toEpsPoints(eps));
            result.put("apps", apps.size());
            result.put("instances", instances.size());
            return result;
        }

        /**
         * 近 1 小时按分钟聚合的事件数曲线；点结构为 {ts, count}（与前端契约一致）
         */
        private static List<Map<String, Object>> epsOfLastHour(List<LoggerEvent> events) {
            long now = System.currentTimeMillis();
            long minute = 60_000L;
            Map<Long, Long> buckets = new HashMap<>();
            for (LoggerEvent e : events) {
                if (e.getTs() >= now - 60 * minute) {
                    buckets.merge(e.getTs() / minute, 1L, Long::sum);
                }
            }
            List<Map<String, Object>> curve = new ArrayList<>();
            for (long i = 59; i >= 0; i--) {
                long bucketTs = (now / minute - i) * minute;
                Map<String, Object> point = new LinkedHashMap<>();
                point.put("ts", bucketTs);
                point.put("count", buckets.getOrDefault(bucketTs / minute, 0L));
                curve.add(point);
            }
            return curve;
        }

        /**
         * 时序引擎返回的 [ts, count] 元组转 {ts, count} 点结构
         */
        private static List<Map<String, Object>> toEpsPoints(List<List<Object>> tuples) {
            List<Map<String, Object>> points = new ArrayList<>();
            if (tuples == null) {
                return points;
            }
            for (List<Object> tuple : tuples) {
                if (CollectionUtils.isEmpty(tuple)) {
                    continue;
                }
                Map<String, Object> point = new LinkedHashMap<>();
                point.put("ts", tuple.get(0));
                point.put("count", tuple.size() > 1 ? tuple.get(1) : 0L);
                points.add(point);
            }
            return points;
        }
    }

    /**
     * 排序比较器（时间升序）
     */
    static final Comparator<LoggerEvent> TS_ORDER = Comparator.comparingLong(LoggerEvent::getTs);
}
