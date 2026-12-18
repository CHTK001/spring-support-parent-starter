package com.chua.starter.travel.controller;

import com.chua.common.support.task.clean.CleanPlan;
import com.chua.common.support.task.clean.CleanReport;
import com.chua.common.support.task.clean.CleanSummary;
import com.chua.common.support.task.clean.CleanFlow;
import com.chua.travel.model.TimeRawPage;
import com.chua.travel.model.TimeRawRecord;
import com.chua.travel.model.TimeRawStat;
import com.chua.travel.spi.TimeRawEngine;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 时间回溯端点：{@code /v2/travel/**}（只读回溯 + 清理预览/执行）。
 *
 * <p>读侧：总览、分页变更、单条记录、行版本链、分片盘点；写侧只有清理（不是业务写入，
 * 数据写入由 {@code ChangeCapture} 与数据湖 Sink 完成）。未装配引擎时端点不注册
 * （宿主 {@code plugin.travel.enabled=false} 或无数据源），前端据 404 呈现未启用空态。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@RestController
@RequestMapping("/v2/travel")
public class TravelController {

    /**
     * 统计单次扫描上限（超出时结果标记截断，不伪造全量）。
     */
    private static final int STATS_MAX_ROWS = 200_000;

    private final TimeRawEngine engine;

    private final CleanFlow cleanFlow;

    /**
     * 构造。
     *
     * @param engine    时间回溯引擎
     * @param cleanFlow 清理编排器
     */
    public TravelController(TimeRawEngine engine, CleanFlow cleanFlow) {
        this.engine = engine;
        this.cleanFlow = cleanFlow;
    }

    /**
     * 总览：最大位点、分片粒度、分片清单与总量。
     *
     * @return 总览
     */
    @GetMapping("/overview")
    public Map<String, Object> overview() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("engine", engine.engine());
        out.put("available", engine.available());
        out.put("maxSeq", engine.maxSeq());
        out.put("supportsSharding", engine.supportsSharding());
        out.put("shardKey", engine.shardKey() == null ? null : engine.shardKey().name());
        out.put("shardTables", engine.shardTables());
        out.put("total", engine.count(com.chua.travel.model.TimeRawQuery.all()));
        return out;
    }

    /**
     * 分页回溯变更（条件见 {@link TravelChangeQuery}）。
     *
     * @param query 查询参数
     * @return 分页结果
     */
    @GetMapping("/changes")
    public Map<String, Object> changes(@ModelAttribute TravelChangeQuery query) {
        TimeRawPage page = engine.read(query.toQuery());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rows", page.rows().stream().map(TravelController::toRow).toList());
        out.put("total", page.total());
        out.put("pageNum", page.pageNum());
        out.put("pageSize", page.pageSize());
        out.put("totalPages", page.totalPages());
        out.put("hasNext", page.hasNext());
        return out;
    }

    /**
     * 按位点取单条记录。
     *
     * @param seq 位点
     * @return 记录；不存在返回 404
     */
    @GetMapping("/records/{seq}")
    public ResponseEntity<Map<String, Object>> record(@PathVariable("seq") long seq) {
        TimeRawRecord record = engine.get(seq);
        if (record == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
        return ResponseEntity.ok(toRow(record));
    }

    /**
     * 行版本链：按库、表、主键指纹列出全部版本（按 seq 升序）。
     *
     * @param database 库名
     * @param table    表名
     * @param pkHash   主键指纹
     * @return 版本列表
     */
    @GetMapping("/rows/{database}/{table}/{pkHash}")
    public List<Map<String, Object>> rowVersions(@PathVariable("database") String database,
                                                 @PathVariable("table") String table,
                                                 @PathVariable("pkHash") String pkHash) {
        String db = normalizeSegment(database);
        return engine.read(com.chua.travel.model.TimeRawQuery.ofRow(db, table, pkHash))
                .rows().stream().map(TravelController::toRow).toList();
    }

    /**
     * 路径段归一化：前端用 {@code -} 占位空库名（避免 URL 双斜杠），后端还原为空串。
     *
     * @param segment 路径段
     * @return 原值或空串
     */
    private static String normalizeSegment(String segment) {
        return segment == null || segment.isBlank() || "-".equals(segment) ? "" : segment;
    }

    /**
     * 物理分片盘点。
     *
     * @return 分片统计
     */
    @GetMapping("/shards")
    public List<TimeRawStat> shards() {
        return engine.shardStats();
    }

    /**
     * 清理预览（只读，不删除）。
     *
     * @return 各提供方可清理量
     */
    @GetMapping("/plan")
    public List<CleanPlan> plan() {
        return cleanFlow.plan();
    }

    /**
     * 执行清理（可按提供方名限定）。
     *
     * @param provider 提供方名（空表示全部）
     * @return 清理结果
     */
    @PostMapping("/clean")
    public Object clean(@RequestParam(value = "provider", required = false) String provider) {
        if (provider == null || provider.isBlank()) {
            CleanSummary summary = cleanFlow.cleanAll();
            return summary;
        }
        CleanReport report = cleanFlow.clean(provider);
        return report;
    }

    /**
     * 行回滚预览：把该行版本链倒序翻译成反向操作与参数化 SQL（只读，不执行）。
     *
     * @param database 库名
     * @param table    表名
     * @param pkHash   主键指纹
     * @return 反做操作列表
     */
    @GetMapping("/rows/{database}/{table}/{pkHash}/rollback")
    public Map<String, Object> rollbackPreview(@PathVariable("database") String database,
                                               @PathVariable("table") String table,
                                               @PathVariable("pkHash") String pkHash) {
        String db = normalizeSegment(database);
        List<TimeRawRecord> versions = engine.read(com.chua.travel.model.TimeRawQuery.ofRow(db, table, pkHash))
                .rows();
        List<com.chua.travel.rollback.RollbackOperation> operations =
                com.chua.travel.rollback.RollbackPlanner.plan(versions);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("database", db);
        out.put("table", table);
        out.put("pkHash", pkHash);
        out.put("versions", versions.size());
        out.put("operations", com.chua.travel.rollback.RollbackPlanner.summarize(operations));
        return out;
    }

    /**
     * 近 N 天变更统计（按天聚合：总量 + 新增/修改/删除/事件）。
     *
     * <p>一次按落库时间窗读取后在内存聚合，单次最多扫描 {@value #STATS_MAX_ROWS} 条；
     * 超出时置 {@code truncated=true}，前端据此提示「统计已截断」，不伪造全量。</p>
     *
     * @param days 天数（1~365，默认 30）
     * @return 按日期升序的每日统计与合计
     */
    @GetMapping("/stats")
    public Map<String, Object> stats(@RequestParam(value = "days", defaultValue = "30") int days) {
        int window = Math.min(Math.max(days, 1), 365);
        long now = System.currentTimeMillis();
        long from = now - window * 86_400_000L;
        List<TimeRawRecord> rows = engine.read(new com.chua.travel.model.TimeRawQuery(
                null, null, null, null, null, null, null, null, null,
                null, null, null, new com.chua.travel.model.TimeRawWindow(from, now + 1), null,
                1, STATS_MAX_ROWS)).rows();

        Map<String, int[]> daily = new java.util.TreeMap<>();
        int[] totals = new int[5];
        for (TimeRawRecord record : rows) {
            String date = java.time.LocalDate.ofInstant(java.time.Instant.ofEpochMilli(record.ingestTime()),
                    java.time.ZoneId.systemDefault()).toString();
            int[] counters = daily.computeIfAbsent(date, key -> new int[5]);
            counters[0]++;
            totals[0]++;
            if ("datalake-event".equals(record.kind())) {
                counters[4]++;
                totals[4]++;
            } else if (record.isInsert()) {
                counters[1]++;
                totals[1]++;
            } else if (record.isUpdate()) {
                counters[2]++;
                totals[2]++;
            } else if (record.isDelete()) {
                counters[3]++;
                totals[3]++;
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, int[]> entry : daily.entrySet()) {
            int[] counters = entry.getValue();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("date", entry.getKey());
            row.put("total", counters[0]);
            row.put("insert", counters[1]);
            row.put("update", counters[2]);
            row.put("delete", counters[3]);
            row.put("event", counters[4]);
            list.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", from);
        out.put("to", now);
        out.put("truncated", rows.size() >= STATS_MAX_ROWS);
        out.put("days", list);
        out.put("totals", Map.of(
                "total", totals[0], "insert", totals[1], "update", totals[2],
                "delete", totals[3], "event", totals[4]));
        return out;
    }

    /**
     * 记录转输出行（字段名与前端约定一致）。
     *
     * @param record 记录
     * @return 输出行
     */
    static Map<String, Object> toRow(TimeRawRecord record) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("seq", record.seq());
        row.put("kind", record.kind());
        row.put("sourceId", record.sourceId());
        row.put("database", record.database());
        row.put("table", record.table());
        row.put("op", record.op());
        row.put("pkHash", record.pkHash());
        row.put("before", record.before());
        row.put("after", record.after());
        row.put("changed", record.changed());
        row.put("payload", record.payload());
        row.put("eventTime", record.eventTime());
        row.put("ingestTime", record.ingestTime());
        row.put("saveTime", record.saveTime());
        row.put("expireAt", record.expireAt());
        row.put("actor", record.actor());
        row.put("traceId", record.traceId());
        row.put("position", record.position());
        row.put("tags", record.tags());
        return row;
    }
}
