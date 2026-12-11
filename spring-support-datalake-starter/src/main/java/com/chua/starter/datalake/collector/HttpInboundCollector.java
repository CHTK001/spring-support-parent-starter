package com.chua.starter.datalake.collector;

import com.chua.datalake.support.model.DataEnvelope;
import com.chua.datalake.support.spi.collection.DataHandler;
import com.chua.datalake.support.spi.collection.PassiveCollector;
import lombok.extern.slf4j.Slf4j;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * HTTP 入站采集器：由外部系统 POST 数据，按「源 → 管线」映射投递。
 *
 * <p>它是 {@link PassiveCollector} 的第一个可用实现，补上此前「接口存在但零实现」的缺口。
 * 与 {@code WebhookInboundAdapter} 的区别：后者自建 HTTP 端口直连引擎、不受采集器管理面
 * 控制；本实现只接管数据、由宿主的 {@code POST /v2/datalake/ingest/{source}} 投喂，
 * 因此能被 {@code CollectorManager} 启动/停止、绑定映射、在控制台看到运行态。</p>
 *
 * <p><b>背压</b>：有界队列（默认 8192）满了直接拒绝并计数，不阻塞调用方线程——
 * 入站接口是外部系统的请求线程，让它无限等待会把对方一起拖死。</p>
 *
 * <p><b>投递语义</b>：至少一次。处理器抛异常时该条不推进（丢弃计数 + 日志），
 * 由外部系统重试；队列不落盘，进程重启会丢未投递数据，需要强一致时用 CDC 采集器。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class HttpInboundCollector implements PassiveCollector {

    /**
     * 协议名（与 {@link #protocol()} 一致）
     */
    public static final String PROTOCOL = "HTTP";

    /**
     * 默认队列容量
     */
    private static final int DEFAULT_CAPACITY = 8192;

    /**
     * 待投递事件
     */
    private record Event(String source, Map<String, Object> payload) {
    }

    /**
     * 有界队列
     */
    private final BlockingQueue<Event> queue;

    /**
     * 源 → 管线映射
     */
    private final Map<String, String> mappings = new ConcurrentHashMap<>();

    /**
     * 数据处理器（由 CollectorManager 注入）
     */
    private volatile DataHandler handler;

    /**
     * 运行标记
     */
    private volatile boolean running;

    /**
     * 投递线程
     */
    private volatile Thread worker;

    /**
     * 接收计数
     */
    private final AtomicLong received = new AtomicLong();

    /**
     * 投递成功计数
     */
    private final AtomicLong delivered = new AtomicLong();

    /**
     * 投递失败（处理器异常）
     */
    private final AtomicLong failed = new AtomicLong();

    /**
     * 丢弃计数（队列满 / 未绑定 / 未运行）
     */
    private final AtomicLong dropped = new AtomicLong();

    /**
     * 构造采集器。
     */
    public HttpInboundCollector() {
        this(DEFAULT_CAPACITY);
    }

    /**
     * 构造采集器（自定义队列容量）。
     *
     * @param capacity 队列容量
     */
    public HttpInboundCollector(int capacity) {
        this.queue = new ArrayBlockingQueue<>(capacity <= 0 ? DEFAULT_CAPACITY : capacity);
    }

    @Override
    public String protocol() {
        return PROTOCOL;
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        Thread thread = new Thread(this::loop, "datalake-http-inbound");
        thread.setDaemon(true);
        thread.start();
        worker = thread;
        log.info("[datalake-collector] HTTP 入站采集器已启动，队列容量={}", queue.remainingCapacity());
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }
        drain(2000L);
        running = false;
        Thread thread = worker;
        if (thread != null) {
            thread.interrupt();
            worker = null;
        }
        log.info("[datalake-collector] HTTP 入站采集器已停止：received={}, delivered={}, failed={}, dropped={}",
                received.get(), delivered.get(), failed.get(), dropped.get());
    }

    @Override
    public boolean drain(long timeoutMillis) {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        while (System.currentTimeMillis() < deadline) {
            if (queue.isEmpty()) {
                return true;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return queue.isEmpty();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public void setHandler(DataHandler handler) {
        this.handler = handler;
    }

    @Override
    public void registerMapping(String source, String pipelineId) {
        if (source == null || source.isBlank() || pipelineId == null || pipelineId.isBlank()) {
            return;
        }
        mappings.put(source, pipelineId);
    }

    @Override
    public void unregisterMapping(String source) {
        if (source == null || source.isBlank()) {
            return;
        }
        mappings.remove(source);
    }

    @Override
    public Map<String, String> getMappings() {
        return Map.copyOf(mappings);
    }

    @Override
    public Set<String> subscribedSources() {
        return Collections.unmodifiableSet(mappings.keySet());
    }

    @Override
    public Map<String, Object> getStatus() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("protocol", PROTOCOL);
        status.put("running", running);
        status.put("mappings", getMappings());
        status.put("queueDepth", queue.size());
        status.put("received", received.get());
        status.put("delivered", delivered.get());
        status.put("failed", failed.get());
        status.put("dropped", dropped.get());
        return status;
    }

    /**
     * 接收一条入站数据。
     *
     * <p>供 {@code POST /v2/datalake/ingest/{source}} 调用；未启动、未绑定或队列满时
     * 返回 false 并计数，由控制层转成可读错误。</p>
     *
     * @param source  源标识（必须已绑定管线）
     * @param payload 业务数据
     * @return true 表示已入队
     */
    public boolean offer(String source, Map<String, Object> payload) {
        if (!running || payload == null || source == null || source.isBlank()) {
            dropped.incrementAndGet();
            return false;
        }
        if (!mappings.containsKey(source)) {
            dropped.incrementAndGet();
            return false;
        }
        received.incrementAndGet();
        boolean accepted = queue.offer(new Event(source, payload));
        if (!accepted) {
            dropped.incrementAndGet();
        }
        return accepted;
    }

    /**
     * 投递循环：从队列取事件，按映射交给数据处理器。
     */
    private void loop() {
        while (running) {
            try {
                Event event = queue.poll(500, TimeUnit.MILLISECONDS);
                if (event == null) {
                    continue;
                }
                dispatch(event);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Throwable t) {
                log.warn("[datalake-collector] 入站投递循环异常: {}", t.getMessage());
            }
        }
    }

    /**
     * 投递单条事件。
     *
     * @param event 事件
     */
    private void dispatch(Event event) {
        String pipelineId = mappings.get(event.source());
        if (pipelineId == null || pipelineId.isBlank()) {
            // 映射在入队后被注销：留痕并按丢弃处理，不猜目标管线
            dropped.incrementAndGet();
            log.debug("[datalake-collector] 源映射已失效，丢弃: {}", event.source());
            return;
        }
        DataHandler target = handler;
        if (target == null) {
            dropped.incrementAndGet();
            return;
        }
        DataEnvelope envelope = new DataEnvelope(new LinkedHashMap<>(event.payload()));
        envelope.setPipelineId(pipelineId);
        envelope.setTimestamp(System.currentTimeMillis());
        try {
            target.handle(pipelineId, envelope);
            delivered.incrementAndGet();
        } catch (Exception e) {
            // 至少一次：不重投，由外部系统按失败响应重试
            failed.incrementAndGet();
            log.warn("[datalake-collector] 入站投递失败: source={}, pipeline={}, error={}",
                    event.source(), pipelineId, e.getMessage());
        }
    }
}
