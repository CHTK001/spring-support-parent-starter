package com.chua.starter.deltalake.controller;

import com.chua.datalake.support.model.DeltaConfigVersion;
import com.chua.datalake.support.model.DeltaEvent;
import com.chua.datalake.support.model.DeltaTimeRange;
import com.chua.datalake.support.spi.history.DeltaHistoryStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据历史版本与时间旅行端点：{@code /v2/delta-history/**}。
 *
 * <p>读侧三件套：按位点 {@code as-of-seq}、按时刻 {@code as-of-time}、区间
 * {@code range}（时间窗与位点窗取交集）；写侧：{@code config/version} 保存配置版本。
 * 未装配存储时端点整体不注册（宿主 {@code datalake.enabled=false} 或无数据源），
 * 前端据 404 呈现未启用空态，不返回假数据。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Slf4j
@RestController
@RequestMapping("/v2/delta-history")
public class DeltaHistoryController {

    private final DeltaHistoryStore store;

    public DeltaHistoryController(DeltaHistoryStore store) {
        this.store = store;
    }

    /**
     * 总览：最大位点 + 分片粒度 + 已建分片表。
     */
    @GetMapping("/overview")
    public Map<String, Object> overview() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("maxSeq", store.maxSeq());
        out.put("shardKey", store.shardKey().name());
        out.put("shardTables", store.shardTables());
        out.put("total", store.countRange(DeltaTimeRange.all()));
        return out;
    }

    /**
     * 时间旅行（按位点）：读 {@code seq <= asOfSeq} 的事件。
     */
    @GetMapping("/as-of-seq/{seq}")
    public List<Map<String, Object>> asOfSeq(@PathVariable("seq") long seq) {
        return store.asOfSeq(seq).stream().map(this::toRow).toList();
    }

    /**
     * 时间旅行（按时刻）：读受理时刻 {@code <= asOf} 的事件。
     */
    @GetMapping("/as-of-time")
    public List<Map<String, Object>> asOfTime(
            @RequestParam("asOf") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime asOf) {
        return store.asOfTime(asOf).stream().map(this::toRow).toList();
    }

    /**
     * 区间读：时间窗 {@code [from, to)} 与位点窗 {@code [seqFrom, seqTo)} 取交集。
     */
    @GetMapping("/range")
    public List<Map<String, Object>> range(
            @RequestParam(value = "from", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(value = "to", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(value = "seqFrom", required = false) Long seqFrom,
            @RequestParam(value = "seqTo", required = false) Long seqTo) {
        return store.readRange(new DeltaTimeRange(from, to, seqFrom, seqTo)).stream().map(this::toRow).toList();
    }

    /**
     * 保存一条配置版本（管线 DSL 等；追加不覆盖）。
     */
    @PostMapping("/config/{bizKey}/version")
    public Map<String, Object> saveVersion(@PathVariable("bizKey") String bizKey,
                                           @RequestBody Map<String, Object> body) {
        String content = body == null ? null : stringOf(body.get("content"));
        String operator = body == null ? null : stringOf(body.get("operator"));
        long version = store.saveConfigVersion(bizKey, content, operator);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("bizKey", bizKey);
        out.put("version", version);
        return out;
    }

    /**
     * 某业务键的全部配置版本（升序）。
     */
    @GetMapping("/config/{bizKey}/versions")
    public List<Map<String, Object>> versions(@PathVariable("bizKey") String bizKey) {
        return store.configVersions(bizKey).stream().map(this::toConfigRow).toList();
    }

    private Map<String, Object> toRow(DeltaEvent event) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("seq", event.getSeq());
        row.put("traceId", event.getTraceId());
        row.put("pipelineId", event.getPipelineId());
        row.put("serviceId", event.getServiceId());
        row.put("source", event.getSource());
        row.put("topics", event.getTopics());
        row.put("eventTime", event.getEventTime());
        row.put("ingestTime", event.getIngestTime());
        row.put("payload", event.getPayload());
        row.put("raw", event.getRaw());
        return row;
    }

    private Map<String, Object> toConfigRow(DeltaConfigVersion version) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("bizKey", version.bizKey());
        row.put("version", version.version());
        row.put("content", version.content());
        row.put("operator", version.operator());
        row.put("createdAt", version.createdAt());
        return row;
    }

    private String stringOf(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
