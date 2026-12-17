package com.chua.starter.logger.store;

import com.chua.common.support.lang.datasource.kv.KvEngine;
import com.chua.common.support.lang.datasource.series.SeriesEngine;
import com.chua.datasource.support.kv.JdbcKvEngine;
import com.chua.starter.logger.event.LoggerEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.sql.Connection;
import java.util.UUID;
import com.chua.common.support.utils.StringUtils;
import com.chua.common.support.utils.CollectionUtils;

/**
 * 持久化日志存储（engine=datasource-bean / redis-bean）：
 * 原始事件落 {@link KvEngine}（带保留期 TTL），每秒事件速率落 {@link SeriesEngine}
 * （target=logger_eps），应用/实例登记与计数复用 KvEngine。
 *
 * <p>键布局：
 * <ul>
 *   <li>事件：{@code logger:{app}:{ts:016d}:{seq:06d}}（字典序即时间序）</li>
 *   <li>应用登记：{@code logger-app:{app}}</li>
 *   <li>实例登记：{@code logger-inst:{app}:{instanceHash}}（TTL 2h）</li>
 *   <li>计数：{@code logger-cnt:{app}:total|error}</li>
 * </ul>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class KvLoggerEventStore implements LoggerEventStore {

    /**
     * JSON 序列化
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 事件速率指标名
     */
    private static final String EPS_TARGET = "logger_eps";

    /**
     * eps 保留期清理最小间隔：事件 KV 有 TTL，时序表没有，靠本清理兜底防无限增长
     */
    private static final long EPS_PURGE_INTERVAL_MILLIS = 3600_000L;

    /**
     * 流式扫描批大小：前缀查询按批拉取、逐批消费，
     * 避免一次性物化全量 KV（大库可达成十万条）把堆打爆
     */
    private static final int SCAN_BATCH = 500;

    /**
     * 单次链路聚合最多扫描的事件条数：与旧「5 万窗口」同量级的防 OOM / 有界延迟硬顶。
     * 降序扫描 + 凑满 limit 个链路早停后，通常远早于该上限即返回；
     * 极端大库且链路极度稀疏时以本值为最终兜底
     */
    private static final int TRACE_SCAN_MAX = 50000;

    private final KvEngine kv;
    private final SeriesEngine series;
    private final long retentionHours;
    private final AtomicInteger seq = new AtomicInteger();

    /**
     * 同类失败仅告警一次的开关（实例级）：主链路旁路写入/查询失败若逐条打印，
     * 会以每秒一批的频率刷屏（缺表事故即因此长期潜伏在静默里）
     */
    private final AtomicBoolean kvWriteWarned = new AtomicBoolean();
    private final AtomicBoolean epsWriteWarned = new AtomicBoolean();
    private final AtomicBoolean epsReadWarned = new AtomicBoolean();
    private final AtomicBoolean epsPurgeWarned = new AtomicBoolean();
    private final AtomicBoolean counterWriteWarned = new AtomicBoolean();
    private final AtomicBoolean counterReadWarned = new AtomicBoolean();
    private final AtomicBoolean registryWarned = new AtomicBoolean();
    private final AtomicBoolean corruptEventWarned = new AtomicBoolean();

    /**
     * 上次 eps 保留期清理时间（毫秒），CAS 防并发重复触发
     */
    private final AtomicLong lastEpsPurgeAt = new AtomicLong();

    /**
     * @param kv             KV 引擎（必填）
     * @param series         时序引擎（可空：无则 eps 由事件扫描聚合）
     * @param retentionHours 保留时长（小时）
     */
    public KvLoggerEventStore(KvEngine kv, SeriesEngine series, long retentionHours) {
        this.kv = kv;
        this.series = series;
        this.retentionHours = retentionHours <= 0 ? 72L : retentionHours;
    }

    @Override
    public void append(List<LoggerEvent> events) {
        if (CollectionUtils.isEmpty(events)) {
            return;
        }
        JdbcKvEngine jdbc = jdbcEngine();
        if (jdbc != null) {
            boolean committed = false;
            try (Connection connection = jdbc.openConnection()) {
                connection.setAutoCommit(false);
                try {
                    for (LoggerEvent event : events) {
                        append(connection, event);
                    }
                    connection.commit();
                    committed = true;
                } catch (Exception e) {
                    try { connection.rollback(); } catch (Exception rollback) { e.addSuppressed(rollback); }
                    throw e;
                }
            } catch (Exception e) {
                if (!committed) {
                    throw new IllegalStateException("日志批次 JDBC 事务写入失败", e);
                }
                log.warn("[logger] 日志批次 JDBC 事务已提交，但连接关闭失败", e);
            }
            Map<String, Integer> counts = new HashMap<>();
            for (LoggerEvent event : events) {
                counts.merge(String.valueOf(event.getApp()), 1, Integer::sum);
            }
            writeCommittedEps(counts);
            return;
        }
        Duration ttl = Duration.ofHours(retentionHours);
        Map<String, Integer> epsCounts = new HashMap<>();
        Set<String> touched = new HashSet<>();
        for (LoggerEvent event : events) {
            String key = eventKey(event);
            try {
                String json = MAPPER.writeValueAsString(event);
                if (kv.supportsTtl()) {
                    kv.put(key, json, ttl);
                } else {
                    kv.put(key, json);
                }
            } catch (Exception e) {
                // 非事务引擎可能已有部分写入；必须报告失败，禁止调用方发布整批成功事件。
                if (kvWriteWarned.compareAndSet(false, true)) {
                    log.warn("[logger] 日志事件 KV 落库失败（本实例仅告警一次）: {}", e.getMessage());
                }
                throw new IllegalStateException("日志事件 KV 写入失败", e);
            }
            // 同一批同 (app, instance) 只探测登记一次，避免逐条 kv.get 的读放大
            if (touched.add(event.getApp() + "|" + event.getInstance())) {
                touchRegistry(event, ttl);
            }
            epsCounts.merge(String.valueOf(event.getApp()), 1, Integer::sum);
            String cntKey = "logger-cnt:" + event.getApp() + ":total";
            String errKey = "logger-cnt:" + event.getApp() + ":error";
            try {
                kv.incr(cntKey);
                if ("ERROR".equalsIgnoreCase(event.getLevel())) {
                    kv.incr(errKey);
                }
            } catch (Exception e) {
                // 计数失败不影响主流程；但必须留痕，否则 total/error 会悄悄失真
                if (counterWriteWarned.compareAndSet(false, true)) {
                    log.warn("[logger] 日志计数累加失败（本实例仅告警一次），total/error 计数可能失真: {}",
                            e.getMessage());
                }
            }
        }
        writeCommittedEps(epsCounts);
    }

    /** Returns the shared JDBC KV engine when this store uses datasource-bean persistence. */
    JdbcKvEngine jdbcEngine() {
        return kv instanceof JdbcKvEngine engine ? engine : null;
    }

    /** Writes a lifecycle event and its counters/registry rows on the caller's transaction. */
    void append(Connection connection, LoggerEvent event) {
        JdbcKvEngine engine = jdbcEngine();
        if (engine == null) {
            throw new IllegalStateException("生命周期事件要求 JDBC KV 引擎");
        }
        try {
            long now = event.getTs() <= 0 ? System.currentTimeMillis() : event.getTs();
            event.setTs(now);
            String key = eventKey(event);
            String json = MAPPER.writeValueAsString(event);
            engine.put(connection, key, json, now + retentionHours * 3_600_000L);
            engine.increment(connection, "logger-cnt:" + event.getApp() + ":total");
            if ("ERROR".equalsIgnoreCase(event.getLevel())) {
                engine.increment(connection, "logger-cnt:" + event.getApp() + ":error");
            }
            String appKey = "logger-app:" + event.getApp();
            Map<String, Object> appNode = readMap(engine.get(connection, appKey, now));
            if (appNode == null || asLong(appNode.get("lastSeen")) < now - 30_000L) {
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("app", event.getApp());
                node.put("lastSeen", now);
                engine.put(connection, appKey, MAPPER.writeValueAsString(node), null);
            }
            String instanceKey = "logger-inst:" + event.getApp() + ":" + shortHash(event.getInstance());
            Map<String, Object> instanceNode = readMap(engine.get(connection, instanceKey, now));
            if (instanceNode == null || asLong(instanceNode.get("lastSeen")) < now - 30_000L) {
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("app", event.getApp());
                node.put("instance", event.getInstance());
                node.put("host", MemoryLoggerEventStore.hostOf(event.getInstance()));
                node.put("lastSeen", now);
                engine.put(connection, instanceKey, MAPPER.writeValueAsString(node), now + Duration.ofHours(2).toMillis());
            }
        } catch (Exception e) {
            throw new IllegalStateException("SDK 生命周期日志事务写入失败", e);
        }
    }

    @Override
    public LoggerPage query(String app, String instance, String level, String keyword, String traceId,
                            String loggerName, Boolean hasTrace,
                            Long start, Long end, String cursor, int limit) {
        return queryInternal(app, instance, level, keyword, traceId, loggerName, hasTrace, start, end, cursor, limit);
    }

    @Override
    public LoggerPage query(String app, String instance, String level, String keyword, String traceId,
                            Long start, Long end, String cursor, int limit) {
        return queryInternal(app, instance, level, keyword, traceId, null, null, start, end, cursor, limit);
    }

    private LoggerPage queryInternal(String app, String instance, String level, String keyword, String traceId,
                                     String loggerName, Boolean hasTrace,
                                     Long start, Long end, String cursor, int limit) {
        Set<String> levels = MemoryLoggerEventStore.levels(level);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase();
        long cTs = 0L;
        long cSeq = 0L;
        String cursorKey = cursor == null ? "" : cursor.trim();
        boolean fullKeyCursor = cursorKey.startsWith("logger:");
        if (!cursorKey.isEmpty() && !fullKeyCursor) {
            String[] parts = cursorKey.split(":");
            if (parts.length >= 2) {
                cTs = parse(parts[0]);
                cSeq = parse(parts[1]);
            }
        }

        String prefix = "logger:" + (app == null || app.isBlank() ? "" : app.trim() + ":");
        String afterKey = fullKeyCursor ? cursorKey : "";
        // 默认页（无游标）改为从最新键倒序取，再翻成时间升序返回：
        // ① 带时间窗走窗口内最新 limit 条；② 不带时间窗走全局最新 limit 条；
        // ③ 应用为空时同一路径（bare `logger:` 前缀的升序扫描在大表上拿不到批次）。
        if (afterKey.isEmpty() && (start == null || app == null || app.isBlank())) {
            return newestPage(prefix, app, instance, levels, kw, traceId, loggerName, hasTrace, start, end, limit);
        }
        // 流式分批扫描：凑满 limit+1 条匹配即可判定还有下一页并收口，
        // 避免全量物化大前缀数据把堆打爆
        List<Object[]> matched = new ArrayList<>();
        int scanned = 0;
        // 首屏若带时间窗，把起始键跳到窗口起点（键内 D16 时间戳与字典序同序）。
        if (afterKey.isEmpty() && start != null && start > 0L) {
            afterKey = prefix + String.format("%016d", Math.max(0L, start - 1L));
        }
        while (matched.size() < limit + 1 && scanned < TRACE_SCAN_MAX) {
            Map<String, String> batch = kv.findAllByPrefix(prefix, afterKey, SCAN_BATCH);
            if (batch.isEmpty()) {
                break;
            }
            boolean windowEnded = false;
            for (Map.Entry<String, String> en : batch.entrySet()) {
                afterKey = en.getKey();
                scanned++;
                long[] order = keyOrder(en.getKey());
                if (order == null) {
                    continue;
                }
                // 升序扫描到窗口终点即收口（键内时间戳与字典序同序）
                if (end != null && end > 0L && order[0] > end) {
                    windowEnded = true;
                    break;
                }
                if (!fullKeyCursor && (order[0] < cTs || (order[0] == cTs && order[1] <= cSeq))) {
                    continue;
                }
                LoggerEvent event = parseEvent(en.getValue());
                if (event == null) {
                    continue;
                }
                if (MemoryLoggerEventStore.match(event, app, instance, levels, kw, traceId, loggerName, hasTrace, start, end)) {
                    matched.add(new Object[]{en.getKey(), event});
                    if (matched.size() > limit) {
                        break;
                    }
                }
            }
            if (windowEnded) {
                break;
            }
        }
        boolean hasMore = matched.size() > limit;
        List<LoggerEvent> items = new ArrayList<>();
        String nextCursor = "";
        int bound = Math.min(limit, matched.size());
        for (int i = 0; i < bound; i++) {
            Object[] row = matched.get(i);
            items.add((LoggerEvent) row[1]);
            nextCursor = (String) row[0];
        }
        return new LoggerPage(items, hasMore ? nextCursor : "");
    }

    /**
     * 首屏默认页：从最新键倒序扫描，取够 {@code limit} 条匹配后翻成时间升序返回。
     *
     * <p>无时间窗的首屏若按升序从最旧键起扫，大表上扫描预算耗尽会返回空页（界面表现为
     * 「日志检索恒空」）。游标留空表示本页即结果，不提供继续翻页。</p>
     *
     * @param prefix     键前缀（{@code logger:} 或 {@code logger:<app>:}）
     * @param app        应用名过滤，可为 null
     * @param instance   实例过滤，可为 null
     * @param levels     级别集合（空集表示不限）
     * @param kw         关键字（已转小写，可为空串）
     * @param traceId    链路标识过滤，可为 null
     * @param loggerName logger 名过滤，可为 null
     * @param hasTrace   是否需要带链路标识，可为 null
     * @param start      起始时间（毫秒），可为 null
     * @param end        结束时间（毫秒），可为 null
     * @param limit      条数上限
     * @return 时间升序的一页事件
     */
    private LoggerPage newestPage(String prefix, String app, String instance, Set<String> levels, String kw,
                                  String traceId, String loggerName, Boolean hasTrace, Long start, Long end, int limit) {
        List<LoggerEvent> collected = new ArrayList<>();
        String beforeKey = "";
        boolean reachedWindowStart = false;
        int scanned = 0;
        // 两个收口条件缺一不可：① 键内时间戳早于窗口起点（倒序扫描后只会更早）；
        // ② 扫描条数预算。缺了它们按 traceId 查一条旧链路会把整张事件表扫穿——
        // 界面表现就是链路详情一直转圈、永远等不到结果。
        while (collected.size() < limit && scanned < TRACE_SCAN_MAX && !reachedWindowStart) {
            Map<String, String> batch = kv.findAllByPrefixDesc(prefix, beforeKey, SCAN_BATCH);
            if (batch.isEmpty()) {
                break;
            }
            for (Map.Entry<String, String> en : batch.entrySet()) {
                beforeKey = en.getKey();
                scanned++;
                long[] order = keyOrder(en.getKey());
                if (order != null && start != null && start > 0L && order[0] < start) {
                    reachedWindowStart = true;
                    break;
                }
                LoggerEvent event = parseEvent(en.getValue());
                if (event == null) {
                    continue;
                }
                if (MemoryLoggerEventStore.match(event, app, instance, levels, kw, traceId, loggerName, hasTrace, start, end)) {
                    collected.add(event);
                    if (collected.size() >= limit) {
                        break;
                    }
                }
            }
        }
        Collections.reverse(collected);
        return new LoggerPage(collected, "");
    }

    @Override
    public List<Map<String, Object>> traces(String app, int limit) {
        return traceSummariesNewestFirst(app, limit, null, false, null, null);
    }

    @Override
    public List<Map<String, Object>> traces(String app, int limit, String provider,
                                            boolean errorOnly, Long start, Long end) {
        return traceSummariesNewestFirst(app, limit, provider, errorOnly, start, end);
    }

    @Override
    public Map<String, Object> statsWithTraceCoverage(String app, String instance) {
        List<LoggerEvent> events = scanEvents(app, 50000);
        List<LoggerEvent> filtered = new ArrayList<>();
        for (LoggerEvent e : events) {
            if (MemoryLoggerEventStore.match(e, app, instance, null, "", null, null, null)) {
                filtered.add(e);
            }
        }
        List<List<Object>> eps = epsFromSeries(app);
        Map<String, Object> result = MemoryLoggerEventStore.StatsCalculator.compute(filtered, eps);
        result.put("traceCoverage", MemoryLoggerEventStore.traceCoverageOf(filtered));
        return result;
    }

    /**
     * 链路摘要：降序（新→旧）流式扫描 + 增量聚合，不物化全量事件。
     *
     * <p>修复点：旧实现升序扫描取「最旧 5 万条」后聚合，大库下新链路落在窗口外，
     * 全局口径永远查不到；现改为从最新事件向旧扫描。降序扫描下，后发现的链路
     * lastTs 必不大于已发现链路的 lastTs，故聚合视图凑满 {@code limit} 个链路即可
     * 早停（top-N 已定局，继续扫描只会给已有链路补充更旧事件）。</p>
     *
     * <p>内存有界：每批至多 {@link #SCAN_BATCH} 条事件，聚合态只保留链路摘要
     * （不保留事件本体）；延迟有界：受早停与 {@link #TRACE_SCAN_MAX} 双重约束。</p>
     *
     * <p>语义说明：早停意味着若某链路的事件跨度极大、且更旧事件落在停止点之后，
     * 其 count/firstTs 按已扫描的最新部分统计——对常规秒级链路无影响，
     * 换取的是任意库容下的有界延迟与新链路必现。</p>
     */
    private List<Map<String, Object>> traceSummariesNewestFirst(String app, int limit, String provider,
                                                                 boolean errorOnly, Long start, Long end) {
        String prefix = "logger:" + (app == null || app.isBlank() ? "" : app.trim() + ":");
        int safeLimit = Math.max(1, Math.min(limit, 200));
        String expectedProvider = provider == null ? "" : provider.trim().toLowerCase();
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
        String beforeKey = "";
        int scanned = 0;
        while (scanned < TRACE_SCAN_MAX) {
            Map<String, String> batch = kv.findAllByPrefixDesc(prefix, beforeKey, SCAN_BATCH);
            if (batch.isEmpty()) {
                break;
            }
            for (Map.Entry<String, String> en : batch.entrySet()) {
                beforeKey = en.getKey();
                LoggerEvent event = parseEvent(en.getValue());
                if (event == null) {
                    continue;
                }
                // 来源过滤在聚合前收口，避免凑满 limit 后再过滤只剩少量结果
                if (!expectedProvider.isEmpty()
                        && !expectedProvider.equals(MemoryLoggerEventStore.traceProviderOf(event))) {
                    continue;
                }
                MemoryLoggerEventStore.accumulateTrace(grouped, event, app);
                scanned++;
            }
            // 错误/时间过滤需摘要完整收口后判定；这里仅在无过滤时用“凑满即停”保持原延迟语义
            if (expectedProvider.isEmpty() && !errorOnly && start == null && end == null && grouped.size() >= safeLimit) {
                break;
            }
        }
        List<Map<String, Object>> finished = MemoryLoggerEventStore.finishTraces(grouped, Math.max(safeLimit, 200));
        List<Map<String, Object>> filtered = MemoryLoggerEventStore.filterTraceRows(finished, null, errorOnly, start, end);
        return filtered.size() > safeLimit ? new ArrayList<>(filtered.subList(0, safeLimit)) : filtered;
    }

    @Override
    public Map<String, Object> stats(String app, String instance) {
        List<LoggerEvent> events = scanEvents(app, 50000);
        List<LoggerEvent> filtered = new ArrayList<>();
        for (LoggerEvent e : events) {
            if (MemoryLoggerEventStore.match(e, app, instance, null, "", null, null, null)) {
                filtered.add(e);
            }
        }
        List<List<Object>> eps = epsFromSeries(app);
        return MemoryLoggerEventStore.StatsCalculator.compute(filtered, eps);
    }

    @Override
    public List<Map<String, Object>> apps() {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> en : kv.findAllByPrefix("logger-app:").entrySet()) {
            Map<String, Object> node = readMap(en.getValue());
            if (node == null || node.get("app") == null) {
                continue;
            }
            String app = String.valueOf(node.get("app"));
            Map<String, Object> row = result.computeIfAbsent("app|" + app, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("app", app);
                m.put("lastSeen", 0L);
                m.put("eventCount", counter(app, "total"));
                m.put("errorCount", counter(app, "error"));
                return m;
            });
            row.put("lastSeen", Math.max((Long) row.get("lastSeen"), asLong(node.get("lastSeen"))));
        }
        for (Map.Entry<String, String> en : kv.findAllByPrefix("logger-inst:").entrySet()) {
            Map<String, Object> node = readMap(en.getValue());
            if (node == null || node.get("app") == null || node.get("instance") == null) {
                continue;
            }
            String app = String.valueOf(node.get("app"));
            Map<String, Object> row = result.get("app|" + app);
            if (row == null) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("app", app);
            m.put("instance", String.valueOf(node.get("instance")));
            m.put("host", String.valueOf(node.getOrDefault("host", "")));
            m.put("lastSeen", asLong(node.get("lastSeen")));
            m.put("eventCount", counter(app, "total"));
            m.put("errorCount", counter(app, "error"));
            result.put("inst|" + app + "|" + node.get("instance"), m);
        }
        return new ArrayList<>(result.values());
    }

    @Override
    public int delete(String app, String instance, String level, Long before) {
        int removed = 0;
        String prefix = "logger:" + (app == null || app.isBlank() ? "" : app.trim() + ":");
        Set<String> levelSet = MemoryLoggerEventStore.levels(level);
        // 被删事件按应用聚合 (total, error) 扣减量：删除是低频管理操作，按批合并扣减避免逐条读改写
        Map<String, long[]> removedByApp = new HashMap<>();
        // 流式分批扫描删除：已删键位于游标之后不会被重访，游标单调推进保证收敛
        String afterKey = "";
        while (true) {
            Map<String, String> batch = kv.findAllByPrefix(prefix, afterKey, SCAN_BATCH);
            if (batch.isEmpty()) {
                break;
            }
            for (Map.Entry<String, String> en : batch.entrySet()) {
                afterKey = en.getKey();
                LoggerEvent event = parseEvent(en.getValue());
                if (event == null) {
                    continue;
                }
                if (MemoryLoggerEventStore.match(event, app, instance, levelSet, "", null, null, before)
                        && kv.delete(en.getKey())) {
                    removed++;
                    long[] counters = removedByApp.computeIfAbsent(String.valueOf(event.getApp()),
                            k -> new long[2]);
                    counters[0]++;
                    if ("ERROR".equalsIgnoreCase(event.getLevel())) {
                        counters[1]++;
                    }
                }
            }
        }
        decrCounters(removedByApp);
        return removed;
    }

    /**
     * 计数器批量扣减（{@link KvEngine} 只有 {@code incr}，无 decr）：读-改-写回退。
     * 计数本身允许短暂漂移（incr 失败仅告警不阻断），这里扣减失败同样只告警，且下限截到 0。
     */
    private void decrCounters(Map<String, long[]> removedByApp) {
        for (Map.Entry<String, long[]> en : removedByApp.entrySet()) {
            adjustCounter("logger-cnt:" + en.getKey() + ":total", -en.getValue()[0]);
            if (en.getValue()[1] > 0) {
                adjustCounter("logger-cnt:" + en.getKey() + ":error", -en.getValue()[1]);
            }
        }
    }

    private void adjustCounter(String key, long delta) {
        try {
            String current = kv.get(key);
            long value = current == null ? 0L : Long.parseLong(current);
            kv.put(key, String.valueOf(Math.max(0L, value + delta)));
        } catch (Exception e) {
            if (counterWriteWarned.compareAndSet(false, true)) {
                log.warn("[logger] 日志计数扣减失败（本实例仅告警一次），应用计数可能偏大: {}", e.getMessage());
            }
        }
    }

    private void touchRegistry(LoggerEvent event, Duration ttl) {
        try {
            long now = System.currentTimeMillis();
            String appKey = "logger-app:" + event.getApp();
            Map<String, Object> appNode = readMap(kv.get(appKey));
            if (appNode == null || asLong(appNode.get("lastSeen")) < now - 30_000L) {
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("app", event.getApp());
                node.put("lastSeen", now);
                kv.put(appKey, MAPPER.writeValueAsString(node));
            }
            String instKey = "logger-inst:" + event.getApp() + ":" + shortHash(event.getInstance());
            Map<String, Object> instNode = readMap(kv.get(instKey));
            if (instNode == null || asLong(instNode.get("lastSeen")) < now - 30_000L) {
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("app", event.getApp());
                node.put("instance", event.getInstance());
                node.put("host", MemoryLoggerEventStore.hostOf(event.getInstance()));
                node.put("lastSeen", now);
                if (kv.supportsTtl()) {
                    kv.put(instKey, MAPPER.writeValueAsString(node), Duration.ofHours(2));
                } else {
                    kv.put(instKey, MAPPER.writeValueAsString(node));
                }
            }
        } catch (Exception e) {
            // 登记失败不影响事件写入；但必须留痕，否则应用/实例列表会静默缺员
            if (registryWarned.compareAndSet(false, true)) {
                log.warn("[logger] 应用/实例登记失败（本实例仅告警一次），应用列表可能缺员: {}",
                        e.getMessage());
            }
        }
    }

    /** 仅在事件事务成功提交后调用；指标失败不回滚日志，也不向调用方报告写入失败。 */
    void writeCommittedEps(Map<String, Integer> epsCounts) {
        if (series == null || epsCounts.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Integer> en : epsCounts.entrySet()) {
            try {
                series.writePoint(EPS_TARGET, appId(en.getKey()), "count", en.getValue(), now);
            } catch (Exception e) {
                // 指标写入失败不影响主流程；但必须留痕，否则缺表等故障会静默退化成扫描聚合
                if (epsWriteWarned.compareAndSet(false, true)) {
                    log.warn("[logger] eps 指标写入失败（本实例仅告警一次），eps 曲线将退化为事件扫描聚合: {}",
                            e.getMessage());
                }
            }
        }
        maybePurgeEps();
    }

    /**
     * 顺带清理过期 eps 点：事件 KV 有保留期 TTL，而时序表没有，
     * 不清理会随时间无限增长。每小时至多触发一次，失败不影响写入主流程。
     */
    private void maybePurgeEps() {
        long now = System.currentTimeMillis();
        long last = lastEpsPurgeAt.get();
        if (now - last < EPS_PURGE_INTERVAL_MILLIS) {
            return;
        }
        if (!lastEpsPurgeAt.compareAndSet(last, now)) {
            return;
        }
        try {
            series.purge(EPS_TARGET, null, now - retentionHours * 3600_000L);
        } catch (Exception e) {
            if (epsPurgeWarned.compareAndSet(false, true)) {
                log.warn("[logger] logger_eps 保留期清理失败（本实例仅告警一次）: {}", e.getMessage());
            }
        }
    }

    private List<List<Object>> epsFromSeries(String app) {
        if (series == null) {
            return null;
        }
        try {
            Long monitorId = app == null || app.isBlank() ? null : appId(app);
            return series.series(EPS_TARGET, monitorId, "count", 1, "1m");
        } catch (Exception e) {
            // 查询失败退化为事件扫描聚合（慢路径）；必须留痕，静默会掩盖缺表等故障
            if (epsReadWarned.compareAndSet(false, true)) {
                log.warn("[logger] eps 曲线查询失败（本实例仅告警一次），统计退化为事件扫描聚合: {}",
                        e.getMessage());
            }
            return null;
        }
    }

    private List<LoggerEvent> scanEvents(String app, int max) {
        List<LoggerEvent> events = new ArrayList<>();
        String prefix = "logger:" + (app == null || app.isBlank() ? "" : app.trim() + ":");
        // 流式分批倒序扫描（新→旧）：取满 max 条即收口，避免全量物化大前缀数据把堆打爆；
        // 大库下保证统计窗口落在最新数据上（升序取最旧 max 条会让新日志永远进不了窗口）
        String beforeKey = "";
        while (events.size() < max) {
            Map<String, String> batch = kv.findAllByPrefixDesc(prefix, beforeKey, SCAN_BATCH);
            if (batch.isEmpty()) {
                break;
            }
            for (Map.Entry<String, String> en : batch.entrySet()) {
                beforeKey = en.getKey();
                LoggerEvent event = parseEvent(en.getValue());
                if (event != null) {
                    events.add(event);
                    if (events.size() >= max) {
                        break;
                    }
                }
            }
        }
        events.sort(MemoryLoggerEventStore.TS_ORDER);
        return events;
    }

    private long counter(String app, String type) {
        try {
            String value = kv.get("logger-cnt:" + app + ":" + type);
            return value == null ? 0L : Long.parseLong(value);
        } catch (Exception e) {
            if (counterReadWarned.compareAndSet(false, true)) {
                log.warn("[logger] 日志计数读取失败（本实例仅告警一次），按 0 处理: {}", e.getMessage());
            }
            return 0L;
        }
    }

    private String eventKey(LoggerEvent event) {
        long ts = event.getTs() <= 0 ? System.currentTimeMillis() : event.getTs();
        event.setTs(ts);
        int s = seq.incrementAndGet() & 0xFFFFF;
        return "logger:" + event.getApp() + ":"
                + String.format("%016d", ts) + ":" + String.format("%06d", s)
                + ":" + UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 从事件键解析 (ts, seq)；解析失败返回 null
     */
    private static long[] keyOrder(String key) {
        String[] parts = key.split(":");
        if (parts.length < 4) {
            return null;
        }
        long ts = parse(parts[2]);
        long seqVal = parse(parts[3]);
        return new long[]{ts, seqVal};
    }

    private LoggerEvent parseEvent(String json) {
        if (StringUtils.isEmpty(json)) {
            return null;
        }
        try {
            return MAPPER.readValue(json, LoggerEvent.class);
        } catch (Exception e) {
            // 坏行静默丢弃会让「少了几条日志」无从察觉，必须留痕（只记长度防刷屏/注入）
            if (corruptEventWarned.compareAndSet(false, true)) {
                log.warn("[logger] 日志事件反序列化失败（本实例仅告警一次），坏行已跳过: 长度={} 原因={}",
                        json.length(), e.getMessage());
            }
            return null;
        }
    }

    private Map<String, Object> readMap(String json) {
        if (StringUtils.isEmpty(json)) {
            return null;
        }
        try {
            return MAPPER.readValue(json, Map.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static long parse(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static long asLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return value == null ? 0L : Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static Long appId(String app) {
        return (long) Math.abs(app.hashCode());
    }

    private static String shortHash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(String.valueOf(value).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 4; i++) {
                sb.append(String.format("%02x", bytes[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return "00000000";
        }
    }
}
