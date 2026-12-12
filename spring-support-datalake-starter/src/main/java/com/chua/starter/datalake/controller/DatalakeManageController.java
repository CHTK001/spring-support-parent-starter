package com.chua.starter.datalake.controller;

import com.chua.common.support.lang.json.Json;
import com.chua.datalake.support.engine.DefaultPipelineEngine;
import com.chua.datalake.support.manager.CollectorManager;
import com.chua.datalake.support.manager.SinkManager;
import com.chua.datalake.support.manager.SubscriberManager;
import com.chua.datalake.support.pipeline.DefaultPipelineManager;
import com.chua.datalake.support.pipeline.JdbcPipelineManager;
import com.chua.datalake.support.server.DatalakeServer;
import com.chua.datalake.support.sink.StatisticSink;
import com.chua.datalake.support.spi.collection.PassiveCollector;
import com.chua.datalake.support.spi.pipeline.PipelineConfig;
import com.chua.datalake.support.spi.sink.DataSink;
import com.chua.datalake.support.spi.stage.StageProcessor;
import com.chua.datalake.support.subscriber.Subscriber;
import com.chua.datalake.support.subscriber.WebhookSubscriber;
import com.chua.datalake.support.spi.history.DeltaHistoryStore;
import com.chua.starter.datalake.collector.HttpInboundCollector;
import com.chua.starter.datalake.service.DlServiceRuntime;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 数据中台管理端点（/v2/datalake/**）。
 *
 * <p>为控制台提供四类只读/变更能力：管线配置 CRUD（含 DSL 原文）、运行统计
 * （StatisticSink 计数）、已登记订阅器、已注册 Sink。数据面（管线执行、投递）
 * 不在本控制器职责内。</p>
 *
 * <p>仅当宿主装配了 {@link DatalakeServer}（即 {@code datalake.enabled=true}）时，
 * 本控制器才由 {@code DatalakeManageAutoConfiguration} 装配；未启用时端点整体 404，
 * 由前端呈现「数据中台未启用」空态。鉴权沿用宿主统一接口鉴权体系，不设免鉴权白名单。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RestController
@RequestMapping("/v2/datalake")
public class DatalakeManageController {

    /**
     * 数据湖服务端（宿主已启用的数据中台实例）
     */
    private final DatalakeServer server;

    /**
     * HTTP 入站采集器（可能为 null：宿主未装配时入站端点返回明确错误）
     */
    private final HttpInboundCollector inboundCollector;

    /**
     * 入站令牌：非空时要求 {@code X-Datalake-Token} 一致，避免公网裸奔
     */
    private final String inboundToken;

    /**
     * 服务运行时（按源路由到服务级采集器实例，可为 null）
     */
    private final DlServiceRuntime serviceRuntime;

    /**
     * 历史存储（可选；装配层注入，管线保存时追加配置版本；未注入时仅保存不留版）
     */
    private volatile DeltaHistoryStore historyStore;

    /**
     * 构造管理端点（无入站采集器，兼容手工装配）。
     *
     * @param server 数据湖服务端
     */
    public DatalakeManageController(DatalakeServer server) {
        this(server, null, "", null);
    }

    /**
     * 构造管理端点。
     *
     * @param server          数据湖服务端
     * @param inboundCollector HTTP 入站采集器，可为 null
     * @param inboundToken    入站令牌，为空表示不校验
     */
    public DatalakeManageController(DatalakeServer server,
                                    HttpInboundCollector inboundCollector,
                                    String inboundToken) {
        this(server, inboundCollector, inboundToken, null);
    }

    /**
     * 构造管理端点。
     *
     * @param server          数据湖服务端
     * @param inboundCollector 全局 HTTP 入站采集器，可为 null
     * @param inboundToken    入站令牌，为空表示不校验
     * @param serviceRuntime  服务运行时，可为 null
     */
    public DatalakeManageController(DatalakeServer server,
                                    HttpInboundCollector inboundCollector,
                                    String inboundToken,
                                    DlServiceRuntime serviceRuntime) {
        this.server = server;
        this.inboundCollector = inboundCollector;
        this.inboundToken = inboundToken;
        this.serviceRuntime = serviceRuntime;
    }

    /**
     * 注入历史存储（装配层调用；可选，未注入时管线保存不写配置版本）。
     *
     * @param historyStore 历史存储，可为 null 表示关闭
     */
    public void setHistoryStore(DeltaHistoryStore historyStore) {
        this.historyStore = historyStore;
    }

    /**
     * 管线清单：id、DSL 原文、审计时间与运行计数。
     *
     * @return 管线列表（按 id 升序）
     */
    @GetMapping("/pipelines")
    public List<Map<String, Object>> pipelines() {
        DefaultPipelineManager manager = pipelineManager();
        List<Map<String, Object>> result = new ArrayList<>();
        for (JdbcPipelineManager.PipelineMeta meta : jdbcMeta(manager)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", meta.getId());
            row.put("dsl", manager.getPipeline(meta.getId()));
            row.put("gmtCreate", meta.getGmtCreate());
            row.put("gmtModified", meta.getGmtModified());
            row.put("count", statisticSink() == null ? 0L : statisticSink().countOf(meta.getId()));
            result.add(row);
        }
        return result;
    }

    /**
     * 单条管线详情（含 DSL 原文与运行计数）。
     *
     * @param id 管线标识
     * @return 管线详情
     */
    @GetMapping("/pipelines/{id}")
    public Map<String, Object> pipeline(@PathVariable("id") String id) {
        DefaultPipelineManager manager = pipelineManager();
        String dsl = manager.getPipeline(id);
        if (dsl == null) {
            throw new IllegalArgumentException("管线不存在: " + id);
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", id);
        row.put("dsl", dsl);
        StatisticSink statistic = statisticSink();
        row.put("count", statistic == null ? 0L : statistic.countOf(id));
        return row;
    }

    /**
     * 新建或更新管线：先校验 DSL 可解析，再写穿数据库并更新引擎编译缓存。
     *
     * @param body 请求体，含 id 与 dsl
     * @return 保存后的管线标识
     */
    @PostMapping("/pipelines")
    public Map<String, Object> savePipeline(@RequestBody Map<String, String> body) {
        String id = body == null ? null : body.get("id");
        String dsl = body == null ? null : body.get("dsl");
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("管线 id 不能为空");
        }
        if (dsl == null || dsl.isBlank()) {
            throw new IllegalArgumentException("管线 DSL 不能为空");
        }
        PipelineConfig config = parseDsl(dsl);
        pipelineManager().savePipeline(id.trim(), dsl);
        recordPipelineVersion(id.trim(), dsl);
        log.info("[datalake-manage] 管线已保存: id={}, stages={}", id,
                config == null || config.getStages() == null ? 0 : config.getStages().size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id.trim());
        return result;
    }

    /**
     * 管线保存后追加一条配置版本（历史存储未装配时跳过，不影响保存本身）。
     */
    private void recordPipelineVersion(String pipelineId, String dsl) {
        DeltaHistoryStore store = historyStore;
        if (store == null) {
            return;
        }
        try {
            store.saveConfigVersion(pipelineId, dsl, null);
        } catch (Exception e) {
            log.warn("[datalake-manage] 管线配置版本写入失败（不影响保存）: pipeline={}, cause={}",
                    pipelineId, e.getMessage(), e);
        }
    }

    /**
     * 删除管线（同步清除数据库与引擎编译缓存）。
     *
     * @param id 管线标识
     * @return 删除结果
     */
    @DeleteMapping("/pipelines/{id}")
    public Map<String, Object> deletePipeline(@PathVariable("id") String id) {
        DefaultPipelineManager manager = pipelineManager();
        if (manager.getPipeline(id) == null) {
            throw new IllegalArgumentException("管线不存在: " + id);
        }
        manager.deletePipeline(id);
        log.info("[datalake-manage] 管线已删除: id={}", id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("deleted", true);
        return result;
    }

    /**
     * 运行统计：总吞吐、管线/订阅器/Sink 数量与单管线计数。
     *
     * @return 统计快照
     */
    @GetMapping("/stats")
    public Map<String, Object> stats() {
        Map<String, Object> result = new LinkedHashMap<>();
        StatisticSink statistic = statisticSink();
        result.put("total", statistic == null ? 0L : statistic.total());
        result.put("pipelines", countPipelines());
        result.put("subscribers", subscriberManager().subscriberCount());
        result.put("sinks", sinkManager().allSinks().size());
        List<Map<String, Object>> perPipeline = new ArrayList<>();
        if (statistic != null) {
            for (String id : pipelineManager().pipelineIds()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", id);
                row.put("count", statistic.countOf(id));
                perPipeline.add(row);
            }
        }
        result.put("perPipeline", perPipeline);
        return result;
    }

    /**
     * 已登记订阅器清单。
     *
     * @return 订阅器列表
     */
    @GetMapping("/subscribers")
    public List<Map<String, Object>> subscribers() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Subscriber subscriber : subscriberManager().subscribers()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("subscriberId", subscriber.subscriberId());
            row.put("topics", subscriber.topics());
            result.add(row);
        }
        return result;
    }

    /**
     * 已注册 Sink 清单（类型 + 是否带数据源）。
     *
     * @return sink 列表
     */
    @GetMapping("/sinks")
    public List<Map<String, Object>> sinks() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (DataSink sink : sinkManager().allSinks()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("type", sink.type());
            row.put("hasDataSource", sink.getDataSource() != null);
            result.add(row);
        }
        return result;
    }

    /**
     * 可用处理段清单。
     *
     * <p>编排编辑器据此渲染 filter / parser / cleaner / standardizer 的可选项；
     * {@code key} 是 {@code 段名-实现名}，DSL 里按段写 {@code {"name": 实现名}}。</p>
     *
     * @return 处理段列表，按 key 排序
     */
    @GetMapping("/stages")
    public List<Map<String, Object>> stages() {
        List<Map<String, Object>> result = new ArrayList<>();
        if (server.getPipelineEngine() instanceof DefaultPipelineEngine engine) {
            for (Map.Entry<String, StageProcessor> entry : engine.stageProcessors().entrySet()) {
                StageProcessor processor = entry.getValue();
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("key", entry.getKey());
                row.put("stage", processor.stage());
                row.put("type", processor.type());
                row.put("impl", processor.getClass().getName());
                result.add(row);
            }
        }
        return result;
    }

    /**
     * 被动采集器清单：协议、运行态、源映射与实现自报状态。
     *
     * <p>采集器由 SPI/OSGi/Spring Bean 提供，宿主只负责发现与绑定；
     * 未安装任何被动采集器时返回空列表，不伪造占位项。</p>
     *
     * @return 采集器列表
     */
    @GetMapping("/collectors")
    public List<Map<String, Object>> collectors() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (PassiveCollector collector : collectorManager().collectors()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("protocol", collector.protocol());
            row.put("running", collector.isRunning());
            row.put("mappings", collector.getMappings());
            row.put("sources", collector.subscribedSources());
            row.put("status", collector.getStatus());
            result.add(row);
        }
        return result;
    }

    /**
     * 绑定源到管线（如 {@code order_db.t_order} → {@code pipeline-001}）。
     *
     * @param protocol 采集器协议
     * @param body     {@code source} 与 {@code pipelineId}
     * @return 绑定结果
     */
    @PostMapping("/collectors/{protocol}/bindings")
    public Map<String, Object> bindCollector(@PathVariable("protocol") String protocol,
                                             @RequestBody Map<String, String> body) {
        String source = body == null ? null : body.get("source");
        String pipelineId = body == null ? null : body.get("pipelineId");
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("source 不能为空");
        }
        if (pipelineId == null || pipelineId.isBlank()) {
            throw new IllegalArgumentException("pipelineId 不能为空");
        }
        PassiveCollector collector = collectorManager().get(protocol);
        if (collector == null) {
            throw new IllegalArgumentException("采集器不存在: " + protocol);
        }
        collector.registerMapping(source, pipelineId);
        log.info("[datalake-manage] 采集器映射已绑定: protocol={}, source={}, pipeline={}",
                protocol, source, pipelineId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocol", collector.protocol());
        result.put("source", source);
        result.put("pipelineId", pipelineId);
        result.put("mappings", collector.getMappings());
        return result;
    }

    /**
     * 注销采集器的源映射。
     *
     * @param protocol 采集器协议
     * @param source   源标识
     * @return 注销结果
     */
    @DeleteMapping("/collectors/{protocol}/bindings")
    public Map<String, Object> unbindCollector(@PathVariable("protocol") String protocol,
                                               @RequestParam("source") String source) {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("source 不能为空");
        }
        PassiveCollector collector = collectorManager().get(protocol);
        if (collector == null) {
            throw new IllegalArgumentException("采集器不存在: " + protocol);
        }
        collector.unregisterMapping(source);
        log.info("[datalake-manage] 采集器映射已注销: protocol={}, source={}", protocol, source);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocol", collector.protocol());
        result.put("source", source);
        result.put("mappings", collector.getMappings());
        return result;
    }

    /**
     * 重新发现采集器实现（OSGi 后装或 Bean 增删后调用）。
     *
     * <p>只触发发现与启停对账，不改任何映射；返回对账后的协议清单便于确认。</p>
     *
     * @return 刷新结果
     */
    @PostMapping("/collectors/refresh")
    public Map<String, Object> refreshCollectors() {
        CollectorManager manager = collectorManager();
        manager.refresh();
        List<String> protocols = new ArrayList<>();
        for (PassiveCollector collector : manager.collectors()) {
            protocols.add(collector.protocol());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("count", protocols.size());
        result.put("protocols", protocols);
        return result;
    }

    /**
     * 新建 HTTP 推送订阅器（出站 Hook）。
     *
     * <p>请求体：{@code id}、{@code url} 必填；{@code topics} 数组可选（空表示全量）；
     * {@code secret} 可选（配置后按 HMAC-SHA256 签名）；{@code timeoutMillis} 可选。</p>
     *
     * @param body 订阅配置
     * @return 订阅器信息
     */
    @PostMapping("/subscribers")
    public Map<String, Object> createSubscriber(@RequestBody Map<String, Object> body) {
        String id = body == null ? null : text(body.get("id"));
        String url = body == null ? null : text(body.get("url"));
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("订阅器 id 不能为空");
        }
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            throw new IllegalArgumentException("url 必须是 http:// 或 https:// 地址");
        }
        if (subscriberManager().contains(id)) {
            throw new IllegalArgumentException("订阅器已存在: " + id);
        }
        Set<String> topics = new LinkedHashSet<>();
        Object rawTopics = body.get("topics");
        if (rawTopics instanceof Iterable<?> iterable) {
            for (Object topic : iterable) {
                if (topic != null && !String.valueOf(topic).isBlank()) {
                    topics.add(String.valueOf(topic));
                }
            }
        }
        long timeoutMillis = number(body.get("timeoutMillis"), 5000L);
        WebhookSubscriber subscriber = new WebhookSubscriber(
                id, server.getOffsetFlow(), url, topics, text(body.get("secret")), timeoutMillis);
        subscriberManager().register(subscriber);
        log.info("[datalake-manage] webhook 订阅器已创建: id={}, url={}, topics={}", id, url, topics);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("subscriberId", id);
        result.put("url", url);
        result.put("topics", topics);
        result.put("timeoutMillis", timeoutMillis);
        return result;
    }

    /**
     * 删除订阅器。
     *
     * @param id 订阅器标识
     * @return 删除结果
     */
    @DeleteMapping("/subscribers/{id}")
    public Map<String, Object> deleteSubscriber(@PathVariable("id") String id) {
        Subscriber removed = subscriberManager().unregister(id);
        if (removed == null) {
            throw new IllegalArgumentException("订阅器不存在: " + id);
        }
        log.info("[datalake-manage] 订阅器已删除: id={}", id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("subscriberId", id);
        result.put("deleted", true);
        return result;
    }

    /**
     * 入站接口：外部系统 POST 数据，按「源 → 管线」映射进入管线编排。
     *
     * <p>配置 {@code datalake.inbound.token} 后必须带 {@code X-Datalake-Token}，
     * 否则 400；未绑定管线或队列满同样返回可读原因，不静默吞掉数据。</p>
     *
     * @param source  源标识（如 {@code device.events}）
     * @param token   入站令牌（可选）
     * @param payload 业务数据
     * @return 受理结果
     */
    @PostMapping("/ingest/{source}")
    public Map<String, Object> ingest(@PathVariable("source") String source,
                                      @RequestHeader(value = "X-Datalake-Token", required = false) String token,
                                      @RequestBody Map<String, Object> payload) {
        if (inboundToken != null && !inboundToken.isBlank()) {
            boolean matched = token != null && java.security.MessageDigest.isEqual(
                    inboundToken.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    token.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (!matched) {
                throw new IllegalArgumentException("入站令牌无效");
            }
        }
        HttpInboundCollector collector = inboundCollector(source);
        if (collector == null) {
            throw new IllegalStateException("HTTP 入站采集器未装配");
        }
        if (!collector.isRunning()) {
            throw new IllegalStateException("HTTP 入站采集器未启动");
        }
        if (!collector.getMappings().containsKey(source)) {
            throw new IllegalArgumentException("源未绑定管线: " + source);
        }
        if (payload == null || payload.isEmpty()) {
            throw new IllegalArgumentException("payload 不能为空");
        }
        if (!collector.offer(source, payload)) {
            throw new IllegalStateException("入站队列已满或源映射失效，请稍后重试");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("accepted", true);
        result.put("source", source);
        result.put("pipelineId", collector.getMappings().get(source));
        return result;
    }

    /**
     * 取 HTTP 入站采集器：优先按源路由到服务级实例，其次回落到全局实例；都没有返回 null。
     *
     * @param source 源标识
     */
    private HttpInboundCollector inboundCollector(String source) {
        if (serviceRuntime != null) {
            HttpInboundCollector scoped = serviceRuntime.httpCollectorFor(source);
            if (scoped != null) {
                return scoped;
            }
        }
        if (inboundCollector != null) {
            return inboundCollector;
        }
        for (PassiveCollector collector : collectorManager().collectors()) {
            if (collector instanceof HttpInboundCollector http) {
                return http;
            }
        }
        return null;
    }

    /**
     * 取被动采集器管理器。
     */
    private CollectorManager collectorManager() {
        CollectorManager manager = server.getCollectorManager();
        if (manager == null) {
            throw new IllegalStateException("采集器管理器不可用");
        }
        return manager;
    }

    /**
     * 把请求体里的任意标量统一成字符串。
     */
    private String text(Object value) {
        return value == null ? null : String.valueOf(value).trim();
    }

    /**
     * 读取数值参数，类型不符或缺失时返回默认值。
     */
    private long number(Object value, long defaultValue) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return value == null ? defaultValue : Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * 参数/状态类错误统一映射为 400，避免落入容器兜底变成无信息的 500。
     *
     * @param ex 参数或状态类异常
     * @return 携带原始错误信息的错误体
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public Map<String, Object> handleBadRequest(RuntimeException ex) {
        log.warn("[datalake-manage] 请求被拒绝: {}", ex.getMessage());
        return Map.of("error", String.valueOf(ex.getMessage()));
    }

    /**
     * 取管线管理器（必须由宿主装配）。
     */
    private DefaultPipelineManager pipelineManager() {
        if (!(server.getPipelineManager() instanceof DefaultPipelineManager manager)) {
            throw new IllegalStateException("管线管理器不可用");
        }
        return manager;
    }

    /**
     * 取 Sink 管理器。
     */
    private SinkManager sinkManager() {
        return server.getSinkManager();
    }

    /**
     * 取订阅管理器。
     */
    private SubscriberManager subscriberManager() {
        return server.getSubscriberManager();
    }

    /**
     * 从已注册 Sink 中定位统计 Sink（未注册时返回 null，计数按 0 处理）。
     */
    private StatisticSink statisticSink() {
        for (DataSink sink : sinkManager().allSinks()) {
            if (sink instanceof StatisticSink statistic) {
                return statistic;
            }
        }
        return null;
    }

    /**
     * 管线元信息：JdbcPipelineManager 提供审计时间；纯内存模式退化为仅 id。
     */
    private List<JdbcPipelineManager.PipelineMeta> jdbcMeta(DefaultPipelineManager manager) {
        if (manager instanceof JdbcPipelineManager jdbc) {
            return jdbc.listMeta();
        }
        List<JdbcPipelineManager.PipelineMeta> result = new ArrayList<>();
        for (String id : manager.pipelineIds()) {
            result.add(new JdbcPipelineManager.PipelineMeta(id, null, null));
        }
        return result;
    }

    /**
     * 统计内存中的管线数量。
     */
    private int countPipelines() {
        int count = 0;
        for (String ignored : pipelineManager().pipelineIds()) {
            count++;
        }
        return count;
    }

    /**
     * 校验 DSL 可解析；失败抛 400，避免把坏配置写进库后引擎侧静默 warn。
     */
    private PipelineConfig parseDsl(String dsl) {
        try {
            return Json.fromJson(dsl, PipelineConfig.class);
        } catch (Exception e) {
            throw new IllegalArgumentException("管线 DSL 解析失败: " + e.getMessage(), e);
        }
    }
}
