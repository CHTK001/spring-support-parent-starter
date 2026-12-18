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
        return engine.read(com.chua.travel.model.TimeRawQuery.ofRow(database, table, pkHash))
                .rows().stream().map(TravelController::toRow).toList();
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
        List<TimeRawRecord> versions = engine.read(com.chua.travel.model.TimeRawQuery.ofRow(database, table, pkHash))
                .rows();
        List<com.chua.travel.rollback.RollbackOperation> operations =
                com.chua.travel.rollback.RollbackPlanner.plan(versions);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("database", database);
        out.put("table", table);
        out.put("pkHash", pkHash);
        out.put("versions", versions.size());
        out.put("operations", com.chua.travel.rollback.RollbackPlanner.summarize(operations));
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
