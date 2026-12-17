package com.chua.starter.datalake.service;

import com.chua.common.support.lang.json.Json;
import com.chua.common.support.spi.ServiceProvider;
import com.chua.datalake.support.model.DataEnvelope;
import com.chua.datalake.support.spi.collection.ActiveCollector;
import com.chua.datalake.support.spi.collection.PassiveCollector;
import com.chua.travel.model.TimeRawRecord;
import com.chua.travel.spi.TimeRawEngine;
import com.chua.datalake.support.spi.pipeline.PipelineEngine;
import com.chua.starter.datalake.collector.HttpInboundCollector;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据湖服务运行时：按服务各起一套采集器实例（主动 + 被动）。
 *
 * <p>与全局 {@code CollectorManager} 的区别：这里的实例归属于具体服务，
 * 同一协议在不同服务里互不共享队列、映射与运行状态；服务停止即实例销毁。</p>
 *
 * <p>每条事件经过这里时补一个 traceId 并记录最近事件时间，供总览页实时展示；
 * 计数直接取自采集器实现自报的状态，不在运行时另做一份累计。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class DlServiceRuntime {

    /**
     * 管线执行引擎（宿主装配）
     */
    private final PipelineEngine engine;

    /**
     * 时间回溯引擎（可选；装配层注入，未注入时历史留痕整体关闭，不影响投递）
     */
    private volatile TimeRawEngine timeRawEngine;

    /**
     * 运行中的服务实例
     */
    private final Map<String, ServiceInstance> instances = new ConcurrentHashMap<>();

    /**
     * 构造运行时。
     *
     * @param engine 管线执行引擎
     */
    public DlServiceRuntime(PipelineEngine engine) {
        this.engine = engine;
    }

    /**
     * 注入时间回溯引擎（装配层调用；可选，未注入时历史留痕关闭）。
     *
     * @param timeRawEngine 时间回溯引擎，可为 null 表示关闭
     */
    public void setTimeRawEngine(TimeRawEngine timeRawEngine) {
        this.timeRawEngine = timeRawEngine;
    }

    /** 时间回溯引擎（未注入返回 null）。 */
    public TimeRawEngine timeRawEngine() {
        return timeRawEngine;
    }

    /**
     * 启动服务：先停掉同名旧实例，再按配置逐个创建采集器。
     *
     * <p>任一采集器创建/启动失败即整体回滚，避免「服务显示运行中、实际只有一半在收数」。</p>
     *
     * @param definition 服务定义
     */
    public synchronized void start(DlServiceDefinition definition) {
        if (definition == null || definition.id() == null || definition.id().isBlank()) {
            throw new IllegalArgumentException("服务 id 不能为空");
        }
        stop(definition.id());
        ServiceInstance instance = new ServiceInstance(definition);
        try {
            for (DlServiceDefinition.CollectorSpec spec : definition.collectors()) {
                if ("active".equalsIgnoreCase(spec.kind())) {
                    ActiveCollector collector = createActiveCollector(spec);
                    collector.setHandler((pipelineId, envelope) -> dispatch(instance, pipelineId, envelope));
                    for (String source : spec.sources()) {
                        if (source != null && !source.isBlank()) {
                            collector.registerMapping(source, definition.pipelineId());
                        }
                    }
                    collector.start(0);
                    instance.add(collector, spec.type(), "active");
                } else {
                    PassiveCollector collector = createPassiveCollector(spec);
                    collector.setHandler((pipelineId, envelope) -> dispatch(instance, pipelineId, envelope));
                    for (String source : spec.sources()) {
                        if (source != null && !source.isBlank()) {
                            collector.registerMapping(source, definition.pipelineId());
                        }
                    }
                    collector.start();
                    instance.add(collector, spec.type(), "passive");
                }
            }
            if (!instance.collectors.isEmpty()) {
                instances.put(definition.id(), instance);
                log.info("[datalake-service] 服务已启动: id={}, collectors={}", definition.id(), instance.collectors.size());
            }
        } catch (Exception e) {
            instance.stopAll();
            throw new IllegalStateException("服务启动失败: " + definition.id() + " - " + e.getMessage(), e);
        }
    }

    /**
     * 投递一条事件：补 traceId、记最近时间，再交给管线引擎。
     *
     * @param instance   服务实例
     * @param pipelineId 管线
     * @param envelope   信封
     */
    private void dispatch(ServiceInstance instance, String pipelineId, DataEnvelope envelope) {
        if (envelope == null) {
            return;
        }
        if (envelope.getTraceId() == null || envelope.getTraceId().isBlank()) {
            envelope.setTraceId(UUID.randomUUID().toString().replace("-", "").substring(0, 16));
        }
        instance.lastTraceId = envelope.getTraceId();
        instance.lastEventAt = System.currentTimeMillis();
        instance.eventTotal.incrementAndGet();
        recordHistory(instance, pipelineId, envelope);
        engine.execute(pipelineId, envelope);
    }

    /**
     * 事件受理后先留痕进历史日志（append 时分配全局 seq 并回写信封痕迹）；
     * 历史未装配或写入失败只告警，不阻断正常投递。
     */
    private void recordHistory(ServiceInstance instance, String pipelineId, DataEnvelope envelope) {
        TimeRawEngine store = timeRawEngine;
        if (store == null) {
            return;
        }
        try {
            long ingestMillis = System.currentTimeMillis();
            Map<String, String> tags = new LinkedHashMap<>();
            tags.put("pipelineId", pipelineId);
            if (instance.definition != null && instance.definition.id() != null) {
                tags.put("serviceId", instance.definition.id());
            }
            if (envelope.getTopics() != null && !envelope.getTopics().isEmpty()) {
                tags.put("topics", String.join(",", envelope.getTopics()));
            }
            TimeRawRecord record = new TimeRawRecord(0L, "datalake-event", pipelineId,
                    "", "", "", "", null, null, null,
                    Json.toJson(envelope.getParsed() == null ? Map.of() : envelope.getParsed()),
                    envelope.getTimestamp() > 0 ? envelope.getTimestamp() : ingestMillis,
                    ingestMillis, 0L, 0L,
                    "", envelope.getTraceId(), "", tags);
            long seq = store.append(record);
            envelope.setSeq(seq);
            envelope.addTrace("travel seq=" + seq);
        } catch (Exception e) {
            log.warn("[datalake-service] 历史留痕失败（不阻断投递）: traceId={}, cause={}",
                    envelope.getTraceId(), e.getMessage(), e);
        }
    }

    /**
     * 停止服务并销毁实例。
     *
     * @param id 服务标识
     */
    public synchronized void stop(String id) {
        ServiceInstance instance = instances.remove(id);
        if (instance == null) {
            return;
        }
        instance.stopAll();
        log.info("[datalake-service] 服务已停止: id={}", id);
    }

    /**
     * 停止全部服务（宿主关闭时调用）。
     */
    public synchronized void stopAll() {
        for (String id : new ArrayList<>(instances.keySet())) {
            stop(id);
        }
    }

    /**
     * 服务是否在运行。
     *
     * @param id 服务标识
     * @return true 表示运行中
     */
    public boolean isRunning(String id) {
        ServiceInstance instance = instances.get(id);
        return instance != null && instance.isRunning();
    }

    /**
     * 服务的采集器运行快照。
     *
     * @param id 服务标识
     * @return 快照；未运行时返回零值
     */
    public Map<String, Object> status(String id) {
        ServiceInstance instance = instances.get(id);
        if (instance == null) {
            Map<String, Object> idle = new LinkedHashMap<>();
            idle.put("running", false);
            idle.put("degraded", false);
            idle.put("healthy", false);
            idle.put("collectors", List.of());
            idle.put("received", 0L);
            idle.put("delivered", 0L);
            idle.put("failed", 0L);
            idle.put("dropped", 0L);
            idle.put("queueDepth", 0L);
            idle.put("eventTotal", 0L);
            idle.put("lastTraceId", null);
            idle.put("lastEventAt", 0L);
            return idle;
        }
        return instance.snapshot();
    }

    /**
     * 全部运行中服务的状态。
     *
     * @return 服务 id → 状态
     */
    public Map<String, Map<String, Object>> statuses() {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (Map.Entry<String, ServiceInstance> entry : instances.entrySet()) {
            result.put(entry.getKey(), entry.getValue().snapshot());
        }
        return result;
    }

    /**
     * 按源找到属于某个服务的 HTTP 入站采集器。
     *
     * @param source 源标识
     * @return 采集器；没有命中返回 null
     */
    public HttpInboundCollector httpCollectorFor(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        for (ServiceInstance instance : instances.values()) {
            for (Object collector : instance.collectors) {
                if (collector instanceof HttpInboundCollector http && http.getMappings().containsKey(source)) {
                    return http;
                }
            }
        }
        return null;
    }

    /**
     * 创建被动采集器实例。
     *
     * @param spec 配置
     * @return 实例
     */
    private PassiveCollector createPassiveCollector(DlServiceDefinition.CollectorSpec spec) {
        String type = spec.type() == null ? "" : spec.type().trim();
        if (type.isEmpty()) {
            throw new IllegalArgumentException("采集器类型不能为空");
        }
        if ("HTTP".equalsIgnoreCase(type)) {
            Object capacity = spec.config().get("capacity");
            int size = capacity instanceof Number number ? number.intValue() : 8192;
            return new HttpInboundCollector(size);
        }
        try {
            PassiveCollector collector = ServiceProvider.of(PassiveCollector.class).getNewExtension(type);
            if (collector != null) {
                if (collector instanceof com.chua.datalake.support.spi.collection.ConfigurableCollector configurable) {
                    configurable.configure(spec.config());
                }
                return collector;
            }
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("采集器实现加载失败: " + type + " - " + e.getMessage(), e);
        }
        throw new IllegalArgumentException("不支持的被动采集器类型: " + type);
    }

    /**
     * 创建主动采集器实例。
     *
     * @param spec 配置
     * @return 实例
     */
    private ActiveCollector createActiveCollector(DlServiceDefinition.CollectorSpec spec) {
        String type = spec.type() == null ? "" : spec.type().trim();
        if (type.isEmpty()) {
            throw new IllegalArgumentException("采集器类型不能为空");
        }
        try {
            ActiveCollector collector = ServiceProvider.of(ActiveCollector.class).getNewExtension(type);
            if (collector == null) {
                throw new IllegalArgumentException("不支持的主动采集器类型: " + type);
            }
            if (collector instanceof com.chua.datalake.support.spi.collection.ConfigurableCollector configurable) {
                configurable.configure(spec.config());
            }
            return collector;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("主动采集器加载失败: " + type + " - " + e.getMessage(), e);
        }
    }

    /**
     * 一个服务的运行实例。
     */
    private static final class ServiceInstance {

        /**
         * 定义快照
         */
        private final DlServiceDefinition definition;

        /**
         * 采集器实例（主动/被动混合，顺序与配置一致）
         */
        private final List<Object> collectors = new ArrayList<>();

        /**
         * 每个实例对应的配置类型
         */
        private final List<String> types = new ArrayList<>();

        /**
         * 每个实例的类别（active / passive）
         */
        private final List<String> kinds = new ArrayList<>();

        /**
         * 经过该服务的累计事件数
         */
        private final java.util.concurrent.atomic.AtomicLong eventTotal = new java.util.concurrent.atomic.AtomicLong();

        /**
         * 最近一条事件的 traceId
         */
        private volatile String lastTraceId;

        /**
         * 最近一条事件时间（毫秒）
         */
        private volatile long lastEventAt;

        /**
         * 构造实例。
         *
         * @param definition 定义
         */
        private ServiceInstance(DlServiceDefinition definition) {
            this.definition = definition;
        }

        /**
         * 追加一个已启动的采集器。
         *
         * @param collector 采集器
         * @param type      配置类型
         * @param kind      active / passive
         */
        private synchronized void add(Object collector, String type, String kind) {
            collectors.add(collector);
            types.add(type == null || type.isBlank() ? protocolOf(collector) : type);
            kinds.add(kind);
        }

        /**
         * 是否任一采集器在运行。
         *
         * @return true 表示运行中
         */
        private boolean isRunning() {
            for (Object collector : collectors) {
                if (runningOf(collector)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * 停止全部采集器。
         */
        private void stopAll() {
            for (Object collector : collectors) {
                try {
                    if (collector instanceof PassiveCollector passive) {
                        passive.stop();
                    }
                    else if (collector instanceof ActiveCollector active) {
                        active.stop();
                    }
                } catch (Throwable t) {
                    log.warn("[datalake-service] 采集器停止异常: service={}, {}", definition.id(), t.getMessage());
                }
            }
        }

        /**
         * 生成状态快照（含计数与 trace）。
         *
         * @return 快照
         */
        private synchronized Map<String, Object> snapshot() {
            List<Map<String, Object>> rows = new ArrayList<>();
            long received = 0;
            long delivered = 0;
            long failed = 0;
            long dropped = 0;
            long queueDepth = 0;
            for (int i = 0; i < collectors.size(); i++) {
                Object collector = collectors.get(i);
                Map<String, Object> status = statusOf(collector);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("kind", kinds.get(i));
                row.put("type", types.get(i));
                row.put("protocol", protocolOf(collector));
                row.put("running", runningOf(collector));
                row.put("mappings", mappingsOf(collector));
                row.put("status", status);
                rows.add(row);
                received += number(status == null ? null : firstPresent(status, "received", "eventCount"));
                delivered += number(status == null ? null : firstPresent(status, "delivered", "eventCount"));
                // 失败/丢弃兼容两类键名：被动采集器用 failed/dropped，脚本采集器用 failureCount/skippedCount；
                // 只认前者会让主动实例的失败永远显示 0（卡片「失败」列不增长）。
                failed += number(status == null ? null : firstPresent(status, "failed", "failureCount"));
                dropped += number(status == null ? null : firstPresent(status, "dropped", "skippedCount"));
                queueDepth += number(status == null ? null : status.get("queueDepth"));
            }
            Map<String, Object> result = new LinkedHashMap<>();
            boolean anyRunning = rows.stream().anyMatch(row -> Boolean.TRUE.equals(row.get("running")));
            boolean allStopped = !rows.isEmpty()
                    && rows.stream().noneMatch(row -> Boolean.TRUE.equals(row.get("running")));
            boolean partialFailure = anyRunning && !allStopped
                    && rows.stream().anyMatch(row -> !Boolean.TRUE.equals(row.get("running")));
            result.put("running", anyRunning);
            result.put("collectors", rows);
            // 部分失败：至少一个采集器没起来/掉线——UI 据此显示 warning 而不是把「任一在跑」说成整体健康
            result.put("degraded", partialFailure);
            result.put("healthy", anyRunning && !partialFailure);
            result.put("received", received);
            result.put("delivered", delivered);
            result.put("failed", failed);
            result.put("dropped", dropped);
            result.put("queueDepth", queueDepth);
            result.put("eventTotal", eventTotal.get());
            result.put("lastTraceId", lastTraceId);
            result.put("lastEventAt", lastEventAt);
            result.put("pipelineId", definition.pipelineId());
            return result;
        }

        /**
         * 采集器协议名。
         *
         * @param collector 采集器
         * @return 协议名
         */
        private static String protocolOf(Object collector) {
            if (collector instanceof PassiveCollector passive) {
                return passive.protocol();
            }
            if (collector instanceof ActiveCollector active) {
                return active.protocol();
            }
            return collector.getClass().getSimpleName();
        }

        /**
         * 采集器运行状态。
         *
         * @param collector 采集器
         * @return true 表示运行中
         */
        private static boolean runningOf(Object collector) {
            if (collector instanceof PassiveCollector passive) {
                return passive.isRunning();
            }
            if (collector instanceof ActiveCollector active) {
                return active.isRunning();
            }
            return false;
        }

        /**
         * 采集器状态。
         *
         * @param collector 采集器
         * @return 状态 Map
         */
        private static Map<String, Object> statusOf(Object collector) {
            if (collector instanceof PassiveCollector passive) {
                return passive.getStatus();
            }
            if (collector instanceof ActiveCollector active) {
                return active.getStatus();
            }
            return Map.of();
        }

        /**
         * 采集器源映射。
         *
         * @param collector 采集器
         * @return 映射
         */
        private static Map<String, String> mappingsOf(Object collector) {
            if (collector instanceof PassiveCollector passive) {
                return passive.getMappings();
            }
            if (collector instanceof ActiveCollector active) {
                return active.getMappings();
            }
            return Map.of();
        }

        /**
         * 数值归一。
         *
         * @param value 原值
         * @return 长整型，非法值按 0
         */
        private static long number(Object value) {
            return value instanceof Number number ? number.longValue() : 0L;
        }

        /**
         * 按优先级取第一个有数值的键（兼容被动采集器的 received/delivered 与脚本采集器的计数别名）。
         *
         * @param status 状态图
         * @param keys   候选键名
         * @return 第一个命中的值，都没有返回 null
         */
        private static Object firstPresent(Map<String, Object> status, String... keys) {
            for (String key : keys) {
                Object value = status.get(key);
                if (value != null) {
                    return value;
                }
            }
            return null;
        }
    }
}
