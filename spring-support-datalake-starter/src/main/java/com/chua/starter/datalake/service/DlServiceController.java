package com.chua.starter.datalake.service;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.task.script.ScriptProvider;
import com.chua.datalake.support.engine.DefaultPipelineEngine;
import com.chua.datalake.support.model.DataEnvelope;
import com.chua.datalake.support.server.DatalakeServer;
import com.chua.datalake.support.spi.collection.ActiveCollector;
import com.chua.datalake.support.spi.collection.PassiveCollector;
import com.chua.datalake.support.spi.sink.DataSink;
import com.chua.datalake.support.sink.StatisticSink;
import com.chua.datalake.support.subscriber.AbstractDatalakeSubscriber;
import com.chua.datalake.support.subscriber.PushPayload;
import com.chua.datalake.support.subscriber.Subscriber;
import com.chua.travel.model.TimeRawPage;
import com.chua.travel.model.TimeRawQuery;
import com.chua.travel.model.TimeRawRecord;
import com.chua.travel.spi.TimeRawEngine;
import com.chua.socket.support.session.SocketSessionTemplate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 数据湖服务管理端点（总览 / 服务管理 / 订阅管理 / 编排管理的数据来源）。
 *
 * <p>与 {@code DatalakeManageController} 的分工：那边是管线、Sink、全局采集器的原始 CRUD；
 * 这里是「服务」聚合（采集器 + 管线 + 订阅）以及 SPI 能力目录。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RestController
@RequestMapping("/v2/datalake")
public class DlServiceController implements DisposableBean {

    /**
     * 服务存储
     */
    private final DlServiceStore store;

    /**
     * 服务运行时
     */
    private final DlServiceRuntime runtime;

    /**
     * 数据湖服务端（取管线管理器与引擎）
     */
    private final DatalakeServer server;

    /**
     * 被禁用而暂时摘下的订阅器（重启后丢失，订阅本身仍是内存态）
     */
    private final Map<String, Subscriber> parked = new ConcurrentHashMap<>();

    /**
     * 正在接收 SSE 快照的客户端
     */
    private final Set<SseEmitter> emitters = ConcurrentHashMap.newKeySet();

    /**
     * 指标趋势采样环形缓冲（每次生成快照时记一条聚合点，默认每秒最多一条，最多保留 1 小时）。
     */
    private final java.util.Deque<Map<String, Object>> trendSamples = new java.util.ArrayDeque<>();

    /**
     * 趋势采样最大点数（2 秒一帧时约 1 小时）。
     */
    private static final int TREND_MAX_SAMPLES = 1_800;

    /**
     * 两次采样最小间隔（毫秒）：/metrics 轮询与 SSE 广播共用快照，避免同一时刻重复记点。
     */
    private static final long TREND_MIN_INTERVAL_MS = 1_000L;

    /**
     * 上次记录趋势采样的时刻。
     */
    private long lastTrendSampleAt;

    /**
     * 快照推送线程（守护线程，宿主关闭即停）
     */
    private final ScheduledExecutorService scheduler = new java.util.concurrent.ScheduledThreadPoolExecutor(1, runnable -> {
        Thread thread = new Thread(runnable, "datalake-service-stream");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 宿主 Socket 会话模板（延迟解析）：同一次快照同时投 SSE 与 Socket；
     * 宿主未启用 socket（如 monitor 进程内装配、单元测试）时静默只走 SSE。
     */
    private final ObjectProvider<SocketSessionTemplate> socketTemplateProvider;

    /**
     * 构造控制器（socket 未装配时的三参形态，测试与旧宿主继续可用）。
     *
     * @param store   服务存储
     * @param runtime 服务运行时
     * @param server  数据湖服务端
     */
    public DlServiceController(DlServiceStore store, DlServiceRuntime runtime, DatalakeServer server) {
        this(store, runtime, server, null);
    }

    /**
     * 构造控制器。
     *
     * @param store   服务存储
     * @param runtime 服务运行时
     * @param server  数据湖服务端
     * @param socketTemplateProvider socket 会话模板提供者（null 时只走 SSE）
     */
    public DlServiceController(DlServiceStore store, DlServiceRuntime runtime, DatalakeServer server,
                               ObjectProvider<SocketSessionTemplate> socketTemplateProvider) {
        this.store = store;
        this.runtime = runtime;
        this.server = server;
        this.socketTemplateProvider = socketTemplateProvider;
        this.scheduler.scheduleAtFixedRate(this::broadcast, 2, 2, TimeUnit.SECONDS);
    }

    /**
     * 宿主关闭：停推送线程并结束未完成的 SSE 连接。
     */
    @Override
    public void destroy() {
        scheduler.shutdownNow();
        for (SseEmitter emitter : emitters) {
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
            }
        }
        emitters.clear();
    }

    /**
     * 服务列表（含运行时状态）。
     *
     * @return 服务列表
     */
    @GetMapping("/services")
    public List<Map<String, Object>> services() {
        Map<String, Map<String, Object>> statuses = runtime.statuses();
        List<Map<String, Object>> result = new ArrayList<>();
        for (DlServiceDefinition definition : store.list()) {
            Map<String, Object> row = toRow(definition);
            row.put("runtime", statuses.getOrDefault(definition.id(),
                    Map.of("running", false, "collectors", List.of())));
            result.add(row);
        }
        return result;
    }

    /**
     * 保存服务（存在即更新），{@code enabled=true} 时立即启动。
     *
     * @param body 请求体
     * @return 保存结果
     */
    @PostMapping("/services")
    public Map<String, Object> save(@RequestBody Map<String, Object> body) {
        DlServiceDefinition definition = parse(body);
        if (definition.pipelineId() == null || definition.pipelineId().isBlank()) {
            throw new IllegalArgumentException("pipelineId 不能为空");
        }
        if (server.getPipelineManager().getPipeline(definition.pipelineId()) == null) {
            throw new IllegalArgumentException("管线不存在: " + definition.pipelineId());
        }
        if (definition.collectors().isEmpty()) {
            throw new IllegalArgumentException("至少配置一个采集器");
        }
        store.save(definition);
        if (definition.enabled()) {
            runtime.start(definition);
        } else {
            runtime.stop(definition.id());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", definition.id());
        result.put("enabled", definition.enabled());
        result.put("running", runtime.isRunning(definition.id()));
        log.info("[datalake-service] 服务已保存: id={}, enabled={}, collectors={}",
                definition.id(), definition.enabled(), definition.collectors().size());
        return result;
    }

    /**
     * 删除服务（先停实例）。
     *
     * @param id 服务标识
     * @return 删除结果
     */
    @DeleteMapping("/services/{id}")
    public Map<String, Object> delete(@PathVariable("id") String id) {
        runtime.stop(id);
        boolean deleted = store.delete(id);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("deleted", deleted);
        return result;
    }

    /**
     * 启动服务。
     *
     * @param id 服务标识
     * @return 运行状态
     */
    @PostMapping("/services/{id}/start")
    public Map<String, Object> start(@PathVariable("id") String id) {
        DlServiceDefinition definition = store.get(id)
                .orElseThrow(() -> new IllegalArgumentException("服务不存在: " + id));
        runtime.start(definition);
        return runtime.status(id);
    }

    /**
     * 停止服务。
     *
     * @param id 服务标识
     * @return 运行状态
     */
    @PostMapping("/services/{id}/stop")
    public Map<String, Object> stop(@PathVariable("id") String id) {
        runtime.stop(id);
        return runtime.status(id);
    }

    /**
     * 订阅明细：在册 + 已禁用的订阅器，供订阅管理页展示与操作。
     *
     * @return 订阅行
     */
    @GetMapping("/subscriptions")
    public List<Map<String, Object>> subscriptions() {
        List<Map<String, Object>> rows = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        for (Subscriber subscriber : server.getSubscriberManager().subscribers()) {
            rows.add(subscriptionRow(subscriber, true));
            seen.add(subscriber.subscriberId());
        }
        for (Map.Entry<String, Subscriber> entry : parked.entrySet()) {
            if (!seen.contains(entry.getKey())) {
                rows.add(subscriptionRow(entry.getValue(), false));
            }
        }
        return rows;
    }

    /**
     * 组装一行订阅信息。
     *
     * @param subscriber 订阅器
     * @param enabled    是否启用
     * @return 行
     */
    private Map<String, Object> subscriptionRow(Subscriber subscriber, boolean enabled) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("subscriberId", subscriber.subscriberId());
        row.put("topics", subscriber.topics());
        row.put("enabled", enabled);
        row.put("type", subscriber.getClass().getSimpleName());
        if (subscriber instanceof AbstractDatalakeSubscriber abstractSubscriber) {
            row.put("offset", abstractSubscriber.currentOffset());
        }
        return row;
    }

    /**
     * 单个服务状态。
     *
     * @param id 服务标识
     * @return 运行状态
     */
    @GetMapping("/services/{id}/status")
    public Map<String, Object> status(@PathVariable("id") String id) {
        return runtime.status(id);
    }

    /**
     * 指标快照（总览/服务管理轮询兜底）：每个服务一行，含采集器计数、队列、
     * 最近 traceId 与管线累计投递数。
     *
     * @return 快照
     */
    @GetMapping("/metrics")
    public Map<String, Object> metrics() {
        return snapshot();
    }

    /**
     * 指标趋势：最近 N 分钟内每个采样点的全域聚合值，供总览页绘制吞吐/失败趋势。
     *
     * <p>采样发生在每次生成快照时（{@code /metrics}、SSE 首帧与 2 秒广播），
     * 相邻采样最小间隔 {@value #TREND_MIN_INTERVAL_MS}ms，最多保留 {@value #TREND_MAX_SAMPLES} 点；
     * 返回时按窗口过滤并降采样到最多 120 点，超过 120 分钟按 120 分钟封顶。</p>
     *
     * @param minutes 回看分钟数（1~120，默认 30）
     * @return 趋势点与采样参数
     */
    @GetMapping("/metrics/history")
    public Map<String, Object> metricsHistory(
            @org.springframework.web.bind.annotation.RequestParam(value = "minutes", defaultValue = "30") int minutes) {
        int window = Math.min(Math.max(minutes, 1), 120);
        long now = System.currentTimeMillis();
        long from = now - window * 60_000L;
        List<Map<String, Object>> points = new ArrayList<>();
        synchronized (trendSamples) {
            for (Map<String, Object> sample : trendSamples) {
                Object at = sample.get("at");
                if (at instanceof Number number && number.longValue() >= from) {
                    points.add(sample);
                }
            }
        }
        int maxPoints = 120;
        if (points.size() > maxPoints) {
            int step = (int) Math.ceil(points.size() / (double) maxPoints);
            List<Map<String, Object>> sampled = new ArrayList<>(maxPoints + 1);
            for (int i = 0; i < points.size(); i += step) {
                sampled.add(points.get(i));
            }
            Map<String, Object> last = points.get(points.size() - 1);
            if (!sampled.get(sampled.size() - 1).equals(last)) {
                sampled.add(last);
            }
            points = sampled;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", from);
        out.put("to", now);
        out.put("minutes", window);
        out.put("intervalMs", 2_000);
        out.put("points", points);
        return out;
    }

    /**
     * 记录一条趋势采样：把快照里各服务的运行时计数汇总成全域聚合点。
     *
     * @param snapshot 刚生成的指标快照
     */
    @SuppressWarnings("unchecked")
    private void recordTrendSample(Map<String, Object> snapshot) {
        long now = System.currentTimeMillis();
        if (now - lastTrendSampleAt < TREND_MIN_INTERVAL_MS) {
            return;
        }
        lastTrendSampleAt = now;
        int running = 0;
        int degraded = 0;
        long received = 0;
        long delivered = 0;
        long failed = 0;
        long dropped = 0;
        long eventTotal = 0;
        long queueDepth = 0;
        Object rawServices = snapshot.get("services");
        if (rawServices instanceof List<?> services) {
            for (Object item : services) {
                if (!(item instanceof Map<?, ?> service)) {
                    continue;
                }
                Object rawRuntime = service.get("runtime");
                if (!(rawRuntime instanceof Map<?, ?> runtime)) {
                    continue;
                }
                Map<String, Object> rt = (Map<String, Object>) runtime;
                if (Boolean.TRUE.equals(rt.get("running"))) {
                    running++;
                }
                if (Boolean.TRUE.equals(rt.get("degraded"))) {
                    degraded++;
                }
                received += longOf(rt.get("received"));
                delivered += longOf(rt.get("delivered"));
                failed += longOf(rt.get("failed"));
                dropped += longOf(rt.get("dropped"));
                eventTotal += longOf(rt.get("eventTotal"));
                queueDepth += longOf(rt.get("queueDepth"));
            }
        }
        Map<String, Object> sample = new LinkedHashMap<>();
        sample.put("at", snapshot.getOrDefault("at", now));
        sample.put("running", running);
        sample.put("degraded", degraded);
        sample.put("received", received);
        sample.put("delivered", delivered);
        sample.put("failed", failed);
        sample.put("dropped", dropped);
        sample.put("eventTotal", eventTotal);
        sample.put("queueDepth", queueDepth);
        synchronized (trendSamples) {
            trendSamples.addLast(sample);
            while (trendSamples.size() > TREND_MAX_SAMPLES) {
                trendSamples.removeFirst();
            }
        }
    }

    /**
     * 数值型字段安全读取（非数字按 0）。
     *
     * @param value 原值
     * @return long 值
     */
    private static long longOf(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    /**
     * SSE 实时快照：每 2 秒推一次 {@code services} 事件，前端用于总览图的数值刷新与动画。
     *
     * @return SSE 连接
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        SseEmitter emitter = new SseEmitter(0L);
        emitters.add(emitter);
        Runnable remove = () -> emitters.remove(emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(error -> remove.run());
        try {
            emitter.send(SseEmitter.event().name("services")
                    .data(com.chua.common.support.lang.json.Json.toJson(snapshot()), MediaType.TEXT_PLAIN));
        } catch (IOException | RuntimeException e) {
            emitters.remove(emitter);
            try {
                emitter.complete();
            } catch (RuntimeException ignored) {
            }
        }
        return emitter;
    }

    /**
     * SPI 能力目录：采集器、Sink、脚本、处理段。
     *
     * @param kind 可选过滤（collector / sink / script / stage），空表示全部
     * @return 目录
     */
    @GetMapping("/spi")
    public Map<String, Object> spi(@org.springframework.web.bind.annotation.RequestParam(value = "kind", required = false) String kind) {
        Map<String, Object> result = new LinkedHashMap<>();
        String selected = kind == null ? "" : kind.trim().toLowerCase();
        if (selected.isEmpty() || "collector".equals(selected)) {
            List<Map<String, Object>> collectors = new ArrayList<>();
            collectors.add(catalogRow("HTTP", "builtin", "HTTP 入站（/v2/datalake/ingest/{source}）"));
            for (String name : extensions(ActiveCollector.class)) {
                collectors.add(catalogRow(name, "spi", "active"));
            }
            for (String name : extensions(PassiveCollector.class)) {
                collectors.add(catalogRow(name, "spi", "passive"));
            }
            result.put("collectors", collectors);
        }
        if (selected.isEmpty() || "sink".equals(selected)) {
            List<Map<String, Object>> sinks = new ArrayList<>();
            for (String name : extensions(DataSink.class)) {
                sinks.add(catalogRow(name, "spi", ""));
            }
            result.put("sinks", sinks);
        }
        if (selected.isEmpty() || "script".equals(selected)) {
            List<Map<String, Object>> scripts = new ArrayList<>();
            for (String name : extensions(ScriptProvider.class)) {
                scripts.add(catalogRow(name, "spi", ""));
            }
            result.put("scripts", scripts);
        }
        if (selected.isEmpty() || "stage".equals(selected)) {
            List<String> stages = new ArrayList<>();
            if (server.getPipelineEngine() instanceof DefaultPipelineEngine engine) {
                stages.addAll(engine.stageProcessors().keySet());
            }
            result.put("stages", stages);
        }
        return result;
    }

    /**
     * 禁用订阅器：从注册表摘下并暂存实例，停止实时投递。
     *
     * @param id 订阅器标识
     * @return 状态
     */
    @PostMapping("/subscribers/{id}/disable")
    public Map<String, Object> disableSubscriber(@PathVariable("id") String id) {
        Subscriber subscriber = server.getSubscriberManager().unregister(id);
        if (subscriber == null) {
            throw new IllegalArgumentException("订阅器不存在: " + id);
        }
        parked.put(id, subscriber);
        return Map.of("subscriberId", id, "enabled", false);
    }

    /**
     * 重新启用被禁用的订阅器。
     *
     * @param id 订阅器标识
     * @return 状态
     */
    @PostMapping("/subscribers/{id}/enable")
    public Map<String, Object> enableSubscriber(@PathVariable("id") String id) {
        Subscriber subscriber = parked.remove(id);
        if (subscriber == null) {
            throw new IllegalArgumentException("没有可恢复的订阅器: " + id);
        }
        server.getSubscriberManager().register(subscriber);
        return Map.of("subscriberId", id, "enabled", true);
    }

    /**
     * 真回放：按历史区间逐条重投递到指定订阅器，成功一条推进一位点（至少一次语义）。
     *
     * <p>区间口径与历史门户一致：请求体可带 {@code from}/{@code to}（seq 闭开区间，
     * {@code from} 缺省 0 表示全量）；历史未装配时明确拒绝而不是假装已回放。
     * 中途投递失败即停，已投条数与当前位点一并回报，便于从失败点续投。</p>
     *
     * @param id   订阅器标识
     * @param body 请求体，可带 {@code from}（起始 seq，闭）
     * @param to   结束 seq（开），请求体 {@code to} 优先于查询参数
     * @return 已投条数与回放后位点
     */
    @PostMapping("/subscribers/{id}/replay")
    public Map<String, Object> replaySubscriber(
            @PathVariable("id") String id,
            @RequestBody(required = false) Map<String, Object> body,
            @org.springframework.web.bind.annotation.RequestParam(value = "to", required = false) Long toParam) {
        Subscriber subscriber = findSubscriber(id);
        if (subscriber == null) {
            throw new IllegalArgumentException("订阅器不存在: " + id);
        }
        TimeRawEngine history = runtime.timeRawEngine();
        if (history == null) {
            throw new IllegalArgumentException("历史回放未启用：宿主未装配时间回溯存储（需引入 spring-support-travel-starter 且配置数据源）");
        }
        long from = 0L;
        Long to = toParam;
        if (body != null) {
            if (body.get("from") instanceof Number number) {
                from = number.longValue();
            }
            if (body.get("to") instanceof Number number) {
                to = number.longValue();
            }
        }
        if (from < 0) {
            from = 0L;
        }
        List<TimeRawRecord> events = readHistory(history, from, to);
        int delivered = 0;
        String error = null;
        for (TimeRawRecord event : events) {
            if (!accepts(subscriber, event)) {
                continue;
            }
            DataEnvelope envelope = toEnvelope(event);
            try {
                subscriber.onPush(PushPayload.of(id, envelope));
                // 按事件 seq 显式置位（订阅器内部 advance() 是 +1 计数，不能对齐全局 seq）；
                // 已被订阅器自身 advance 的老实现，后续 advanceTo 只会在 seq 更大时前进，不冲突。
                if (subscriber instanceof AbstractDatalakeSubscriber abstractSubscriber) {
                    abstractSubscriber.advanceTo(event.seq());
                }
                delivered++;
            } catch (Exception e) {
                error = e.getMessage();
                break;
            }
        }
        long offset = subscriber instanceof AbstractDatalakeSubscriber abstractSubscriber
                ? abstractSubscriber.currentOffset() : from;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("subscriberId", id);
        result.put("delivered", delivered);
        result.put("from", from);
        result.put("to", to);
        result.put("offset", offset);
        if (error != null) {
            result.put("error", error);
        }
        return result;
    }

    /** 回放筛选：订阅器声明的主题为空表示全收；事件主题与之无交集时跳过（不投递、不推进）。 */
    private boolean accepts(Subscriber subscriber, TimeRawRecord event) {
        java.util.Set<String> wanted = subscriber.topics();
        if (wanted == null || wanted.isEmpty()) {
            return true;
        }
        java.util.Set<String> actual = topicsOf(event);
        if (actual == null || actual.isEmpty()) {
            return false;
        }
        return !java.util.Collections.disjoint(wanted, actual);
    }

    /**
     * 读回放事件：按 seq 窗分页读取数据湖事件（kind=datalake-event），页大小 1000。
     *
     * @param store 时间回溯引擎
     * @param from  起始 seq（含）
     * @param to    结束 seq（不含，null 表示到最新）
     * @return 事件列表（按 seq 升序）
     */
    private List<TimeRawRecord> readHistory(TimeRawEngine store, long from, Long to) {
        List<TimeRawRecord> out = new ArrayList<>();
        int pageNum = 1;
        while (pageNum <= 10_000) {
            TimeRawPage page = store.read(new TimeRawQuery("datalake-event", null, null, null, null,
                    null, null, null, null, from, to, null, null, null, pageNum, 1_000));
            out.addAll(page.rows());
            if (!page.hasNext()) {
                break;
            }
            pageNum++;
        }
        return out;
    }

    /**
     * 记录标签里的主题集合。
     *
     * @param event 记录
     * @return 主题集合
     */
    private java.util.Set<String> topicsOf(TimeRawRecord event) {
        String raw = event.tags().get("topics");
        if (raw == null || raw.isBlank()) {
            return java.util.Set.of();
        }
        java.util.Set<String> topics = new java.util.LinkedHashSet<>();
        for (String part : raw.split(",")) {
            if (!part.isBlank()) {
                topics.add(part.trim());
            }
        }
        return topics;
    }

    /** 历史记录还原为信封（回放投递用；payload 作业务数据，seq 作位点）。 */
    private DataEnvelope toEnvelope(TimeRawRecord event) {
        DataEnvelope envelope = new DataEnvelope();
        envelope.setSeq(event.seq());
        envelope.setTraceId(event.traceId());
        envelope.setPipelineId(event.tags().get("pipelineId"));
        envelope.setTopics(topicsOf(event));
        envelope.setParsed(payloadOf(event.payload()));
        if (event.ingestTime() > 0) {
            envelope.setTimestamp(event.ingestTime());
        }
        envelope.addTrace("travel replay seq=" + event.seq());
        return envelope;
    }

    /**
     * 解析载荷 JSON。
     *
     * @param payload JSON 串
     * @return Map；空或非法返回空 map
     */
    private Map<String, Object> payloadOf(String payload) {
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
     * 参数/状态错误统一 400。
     *
     * @param ex 异常
     * @return 错误体
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public Map<String, Object> badRequest(RuntimeException ex) {
        return Map.of("error", String.valueOf(ex.getMessage()));
    }

    /**
     * 生成指标快照。
     *
     * @return 快照
     */
    private Map<String, Object> snapshot() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("at", System.currentTimeMillis());
        StatisticSink statistic = statisticSink();
        List<Map<String, Object>> services = new ArrayList<>();
        for (DlServiceDefinition definition : store.list()) {
            Map<String, Object> row = toRow(definition);
            row.put("runtime", runtime.status(definition.id()));
            row.put("count", statistic == null ? 0L : statistic.countOf(definition.pipelineId()));
            services.add(row);
        }
        root.put("services", services);
        recordTrendSample(root);
        return root;
    }

    /**
     * 推送一次快照：单一广播点同时投 SSE 与 Socket（与账号模块双通道同口径）。
     *
     * <p>SSE 无订阅者时不能提前 return——否则 socket 通道整条失效；
     * socket 未装配时静默跳过。信封沿用 SSE 的 {@code services} 快照 JSON：
     * Socket 侧事件名 {@code message}、体为 {@code {module:"datalake", event:"services", data:快照, timestamp}}，
     * 前端 {@code subscribe("datalake", "services")} 与 SSE 的 {@code services} 命名帧共用同一处理。</p>
     */
    private void broadcast() {
        Map<String, Object> snap = snapshot();
        String json = com.chua.common.support.lang.json.Json.toJson(snap);
        broadcastSse(json);
        broadcastSocket(json, snap);
    }

    /** 投递到 SSE 订阅者；无订阅者直接跳过（socket 通道仍要继续）。 */
    private void broadcastSse(String json) {
        if (emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().name("services").data(json, MediaType.TEXT_PLAIN));
            } catch (IOException | RuntimeException e) {
                emitters.remove(emitter);
                try {
                    emitter.complete();
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    /** 投递到宿主 Socket；未装配或未就绪时静默跳过，不抛给业务线程。 */
    private void broadcastSocket(String json, Map<String, Object> snap) {
        SocketSessionTemplate template = socketTemplateProvider == null ? null : socketTemplateProvider.getIfAvailable();
        if (template == null) {
            return;
        }
        try {
            if (!template.isReady()) {
                return;
            }
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("module", "datalake");
            envelope.put("event", "services");
            envelope.put("data", snap);
            envelope.put("timestamp", System.currentTimeMillis());
            template.broadcast("message", com.chua.common.support.lang.json.Json.toJson(envelope));
        } catch (RuntimeException e) {
            log.debug("[datalake-socket] 广播失败: {}", e.getMessage());
        }
    }

    /**
     * 取统计 Sink（未注册时返回 null，计数按 0 处理）。
     *
     * @return 统计 Sink
     */
    private StatisticSink statisticSink() {
        for (DataSink sink : server.getSinkManager().allSinks()) {
            if (sink instanceof StatisticSink statistic) {
                return statistic;
            }
        }
        return null;
    }

    /**
     * 按 id 找订阅器（先查注册表，再查被禁用的暂存）。
     *
     * @param id 标识
     * @return 订阅器
     */
    private Subscriber findSubscriber(String id) {
        for (Subscriber subscriber : server.getSubscriberManager().subscribers()) {
            if (subscriber.subscriberId().equals(id)) {
                return subscriber;
            }
        }
        return parked.get(id);
    }

    /**
     * 把定义铺平成接口行。
     *
     * @param definition 定义
     * @return 行
     */
    private Map<String, Object> toRow(DlServiceDefinition definition) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", definition.id());
        row.put("name", definition.name());
        row.put("pipelineId", definition.pipelineId());
        row.put("enabled", definition.enabled());
        row.put("collectors", definition.collectors());
        row.put("gmtCreate", definition.gmtCreate());
        row.put("gmtModified", definition.gmtModified());
        return row;
    }

    /**
     * 解析请求体。
     *
     * @param body 请求体
     * @return 定义
     */
    @SuppressWarnings("unchecked")
    private DlServiceDefinition parse(Map<String, Object> body) {
        if (body == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        String id = text(body.get("id"));
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("服务 id 不能为空");
        }
        List<DlServiceDefinition.CollectorSpec> collectors = new ArrayList<>();
        Object rawCollectors = body.get("collectors");
        if (rawCollectors instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                if (!(item instanceof Map)) {
                    continue;
                }
                Map<String, Object> map = (Map<String, Object>) item;
                List<String> sources = new ArrayList<>();
                Object rawSources = map.get("sources");
                if (rawSources instanceof Iterable<?> sourceIterable) {
                    for (Object source : sourceIterable) {
                        if (source != null && !String.valueOf(source).isBlank()) {
                            sources.add(String.valueOf(source));
                        }
                    }
                }
                collectors.add(new DlServiceDefinition.CollectorSpec(
                        text(map.get("kind")),
                        text(map.get("type")),
                        map.get("config") instanceof Map ? (Map<String, Object>) map.get("config") : Map.of(),
                        sources));
            }
        }
        long now = System.currentTimeMillis();
        return new DlServiceDefinition(
                id.trim(),
                text(body.get("name")),
                text(body.get("pipelineId")),
                collectors,
                Boolean.parseBoolean(String.valueOf(body.getOrDefault("enabled", false))),
                now,
                now);
    }

    /**
     * 文本归一。
     *
     * @param value 原值
     * @return 字符串或 null
     */
    private String text(Object value) {
        return value == null ? null : String.valueOf(value).trim();
    }

    /**
     * 列出某类 SPI 的注册名。
     *
     * @param type 接口
     * @param <T>  类型
     * @return 名称列表
     */
    private <T> List<String> extensions(Class<T> type) {
        try {
            return new ArrayList<>(ServiceProvider.of(type).getExtensions());
        } catch (RuntimeException e) {
            log.warn("[datalake-service] SPI 枚举失败: {} - {}", type.getSimpleName(), e.getMessage());
            return List.of();
        }
    }

    /**
     * 目录行。
     *
     * @param name   名称
     * @param source builtin / spi
     * @param note   说明
     * @return 行
     */
    private Map<String, Object> catalogRow(String name, String source, String note) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", name);
        row.put("source", source);
        if (note != null && !note.isBlank()) {
            row.put("note", note);
        }
        return row;
    }
}
