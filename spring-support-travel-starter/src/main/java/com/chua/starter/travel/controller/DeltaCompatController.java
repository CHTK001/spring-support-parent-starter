package com.chua.starter.travel.controller;

import com.chua.common.support.lang.json.Json;
import com.chua.travel.model.TimeRawPage;
import com.chua.travel.model.TimeRawQuery;
import com.chua.travel.model.TimeRawRecord;
import com.chua.travel.model.TimeRawStat;
import com.chua.travel.model.TimeRawWindow;
import com.chua.travel.spi.TimeRawEngine;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 旧数据湖历史端点兼容层：{@code /v2/delta-history/**}。
 *
 * <p>数据湖历史存储已删除，本层把同一批「管线事件」从时间回溯存储读取
 * （{@code kind=datalake-event}）并按旧响应形状输出，前端历史页无需改动。
 * 只保留读面（总览/位点/时刻/区间/分页/分片/导出）；旧「配置版本」两端点没有
 * 对应数据，不再提供。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@RestController
@RequestMapping("/v2/delta-history")
public class DeltaCompatController {

    /**
     * 数据湖事件类型。
     */
    private static final String KIND = "datalake-event";

    /**
     * 非分页读的上限（旧实现也是整段读，这里给硬顶防止一次拖垮内存）。
     */
    private static final int MAX_ROWS = 100_000;

    private final TimeRawEngine engine;

    /**
     * 构造。
     *
     * @param engine 时间回溯引擎
     */
    public DeltaCompatController(TimeRawEngine engine) {
        this.engine = engine;
    }

    /**
     * 总览：最大位点 + 分片粒度 + 已建分片表 + 总量。
     *
     * @return 总览
     */
    @GetMapping("/overview")
    public Map<String, Object> overview() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("maxSeq", engine.maxSeq());
        out.put("shardKey", engine.shardKey() == null ? "DAY" : engine.shardKey().name());
        out.put("shardTables", engine.shardTables());
        out.put("total", engine.count(new TimeRawQuery(KIND, null, null, null, null, null, null,
                null, null, null, null, null, null, null, 1, 1)));
        return out;
    }

    /**
     * 按位点读（闭区间，整段）。
     *
     * @param seq 位点
     * @return 事件行
     */
    @GetMapping("/as-of-seq/{seq}")
    public List<Map<String, Object>> asOfSeq(@PathVariable("seq") long seq) {
        return rows(query(null, null, null, seq + 1, 1, MAX_ROWS));
    }

    /**
     * 按位点读（分页）。
     *
     * @param seq      位点（闭）
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping("/as-of-seq/{seq}/page")
    public Map<String, Object> asOfSeqPage(@PathVariable("seq") long seq,
                                           @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
                                           @RequestParam(value = "pageSize", defaultValue = "20") int pageSize) {
        return pageOf(query(null, null, null, seq + 1, pageNum, pageSize));
    }

    /**
     * 按时刻读（闭区间，整段）。
     *
     * @param asOf 时刻
     * @return 事件行
     */
    @GetMapping("/as-of-time")
    public List<Map<String, Object>> asOfTime(
            @RequestParam("asOf") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime asOf) {
        return rows(query(null, toMillis(asOf.plusNanos(1)), null, null, 1, MAX_ROWS));
    }

    /**
     * 按时刻读（分页）。
     *
     * @param asOf     时刻（闭）
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping("/as-of-time/page")
    public Map<String, Object> asOfTimePage(
            @RequestParam("asOf") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime asOf,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize) {
        return pageOf(query(null, toMillis(asOf.plusNanos(1)), null, null, pageNum, pageSize));
    }

    /**
     * 区间读（整段）。
     *
     * @param from    时间头
     * @param to      时间尾
     * @param seqFrom 位点头
     * @param seqTo   位点尾
     * @return 事件行
     */
    @GetMapping("/range")
    public List<Map<String, Object>> range(
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(value = "seqFrom", required = false) Long seqFrom,
            @RequestParam(value = "seqTo", required = false) Long seqTo) {
        return rows(query(toMillis(from), toMillis(to), seqFrom, seqTo, 1, MAX_ROWS));
    }

    /**
     * 区间读（分页）。
     *
     * @param from     时间头
     * @param to       时间尾
     * @param seqFrom  位点头
     * @param seqTo    位点尾
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @return 分页结果
     */
    @GetMapping("/range-page")
    public Map<String, Object> rangePage(
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(value = "seqFrom", required = false) Long seqFrom,
            @RequestParam(value = "seqTo", required = false) Long seqTo,
            @RequestParam(value = "pageNum", defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize) {
        return pageOf(query(toMillis(from), toMillis(to), seqFrom, seqTo, pageNum, pageSize));
    }

    /**
     * 分片盘点。
     *
     * @return 分片统计（旧字段名）
     */
    @GetMapping("/shards")
    public List<Map<String, Object>> shards() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (TimeRawStat stat : engine.shardStats()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("tableName", stat.shard());
            row.put("rowCount", stat.count());
            row.put("earliest", iso(stat.earliest()));
            row.put("latest", iso(stat.latest()));
            out.add(row);
        }
        return out;
    }

    /**
     * CSV 导出（与旧实现同列）。
     *
     * @param mode     seq / time / range
     * @param from     区间下界
     * @param to       区间上界（time 模式为闭）
     * @param seqFrom  位点下界
     * @param seqTo    位点上界（seq 模式为闭）
     * @return CSV 响应
     */
    @GetMapping("/export")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(value = "mode", required = false) String mode,
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(value = "seqFrom", required = false) Long seqFrom,
            @RequestParam(value = "seqTo", required = false) Long seqTo) {
        String selected = mode == null ? "" : mode.trim().toLowerCase(java.util.Locale.ROOT);
        TimeRawQuery query;
        if ("seq".equals(selected)) {
            query = query(null, null, null, seqTo == null ? null : seqTo + 1, 1, MAX_ROWS);
        } else if ("time".equals(selected)) {
            query = query(null, to == null ? null : toMillis(to.plusNanos(1)), null, null, 1, MAX_ROWS);
        } else {
            query = query(toMillis(from), toMillis(to), seqFrom, seqTo, 1, MAX_ROWS);
        }
        List<TimeRawRecord> events = engine.read(query).rows();
        StringBuilder sb = new StringBuilder("\uFEFFseq,traceId,pipelineId,serviceId,source,eventTime,ingestTime,payload\n");
        for (TimeRawRecord event : events) {
            Map<String, Object> row = toRow(event);
            sb.append(String.join(",",
                            csv(row.get("seq")),
                            csv(row.get("traceId")),
                            csv(row.get("pipelineId")),
                            csv(row.get("serviceId")),
                            csv(row.get("source")),
                            csv(row.get("eventTime")),
                            csv(row.get("ingestTime")),
                            csv(row.get("payload"))))
                    .append('\n');
        }
        byte[] body = sb.toString().getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"delta-history.csv\"")
                .contentLength(body.length)
                .body(body);
    }

    /**
     * 组装查询条件（kind 固定为 data event；时间窗口按落库时间）。
     *
     * @param from     时间头
     * @param to       时间尾
     * @param seqFrom  位点头
     * @param seqTo    位点尾
     * @param pageNum  页码
     * @param pageSize 每页条数
     * @return 查询条件
     */
    private TimeRawQuery query(Long fromMillis, Long toMillis, Long seqFrom, Long seqTo,
                               int pageNum, int pageSize) {
        return new TimeRawQuery(KIND, null, null, null, null, null, null, null, null,
                seqFrom, seqTo, null, new TimeRawWindow(fromMillis, toMillis), null,
                pageNum, pageSize);
    }

    /**
     * 读并映射。
     *
     * @param query 条件
     * @return 事件行
     */
    private List<Map<String, Object>> rows(TimeRawQuery query) {
        return engine.read(query).rows().stream().map(DeltaCompatController::toRow).toList();
    }

    /**
     * 分页映射。
     *
     * @param query 条件
     * @return 分页结果
     */
    private Map<String, Object> pageOf(TimeRawQuery query) {
        TimeRawPage page = engine.read(query);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("rows", page.rows().stream().map(DeltaCompatController::toRow).toList());
        out.put("total", page.total());
        out.put("pageNum", page.pageNum());
        out.put("pageSize", page.pageSize());
        out.put("totalPages", page.totalPages());
        out.put("hasNext", page.hasNext());
        return out;
    }

    /**
     * 记录转旧行形状（字段名与前端 `DeltaEventRow` 一致）。
     *
     * @param record 记录
     * @return 行
     */
    static Map<String, Object> toRow(TimeRawRecord record) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("seq", record.seq());
        row.put("traceId", blankToNull(record.traceId()));
        row.put("pipelineId", blankToNull(record.tags().get("pipelineId")));
        row.put("serviceId", blankToNull(record.tags().get("serviceId")));
        row.put("source", blankToNull(record.sourceId()));
        String topics = record.tags().get("topics");
        List<String> topicList = new ArrayList<>();
        if (topics != null && !topics.isBlank()) {
            for (String part : topics.split(",")) {
                if (!part.isBlank()) {
                    topicList.add(part.trim());
                }
            }
        }
        row.put("topics", topicList);
        row.put("eventTime", iso(record.eventTime()));
        row.put("ingestTime", iso(record.ingestTime()));
        row.put("payload", payloadOf(record.payload()));
        row.put("raw", null);
        return row;
    }

    /**
     * 解析载荷 JSON。
     *
     * @param payload JSON 串
     * @return Map；空/非法返回空 map
     */
    private static Map<String, Object> payloadOf(String payload) {
        if (payload == null || payload.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = Json.fromJson(payload);
            return parsed == null ? Map.of() : parsed;
        } catch (Exception e) {
            return Map.of();
        }
    }

    /**
     * 毫秒转 ISO 文本（0 返回 null）。
     *
     * @param millis 毫秒
     * @return ISO 文本
     */
    private static String iso(long millis) {
        if (millis <= 0) {
            return null;
        }
        return LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), ZoneId.systemDefault()).toString();
    }

    /**
     * 本地时间转毫秒。
     *
     * @param time 本地时间
     * @return 毫秒；null 返回 null
     */
    private static Long toMillis(LocalDateTime time) {
        return time == null ? null : time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    /**
     * 空串归一为 null。
     *
     * @param value 原值
     * @return null 或原值
     */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /**
     * CSV 单元格转义。
     *
     * @param value 值
     * @return 转义后文本
     */
    private static String csv(Object value) {
        String s = value == null ? "" : String.valueOf(value);
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
