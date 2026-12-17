package com.chua.starter.datasource.support.dispatcher;

import com.chua.common.support.concurrent.dispatcher.DispatcherConfig;
import com.chua.common.support.concurrent.dispatcher.DispatcherDefinition;
import com.chua.common.support.concurrent.dispatcher.DispatcherProvider;
import com.chua.common.support.concurrent.dispatcher.DispatchAcknowledgment;
import com.chua.common.support.concurrent.dispatcher.message.DeadLetterPortal;
import com.chua.common.support.concurrent.dispatcher.message.DeadLetterRecord;
import com.chua.common.support.lang.json.Json;
import com.chua.common.support.spi.annotations.Spi;
import com.chua.spring.support.configuration.SpringBeanUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 基于 JDBC outbox 的 {@code datasource-bean} 分发器。
 * <p>
 * 发布即落库（{@code sys_queue_message}），订阅侧按主题轮询、乐观领取（
 * {@code UPDATE ... WHERE id=? AND status=0}）后投递：成功删行，失败按退避重试，
 * 超过次数转死信并写入门户。不依赖具体数据库特性（不使用 {@code SKIP LOCKED}），
 * 多实例同时轮询也不会重复领取同一条消息。
 * </p>
 * <p>
 * 表结构由本模块 {@code db/init/V1.0__init_all_datasource.sql} 维护（2026-12-17 由 V2.3 + V2.4 合并），业务不得直接读写。
 * </p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@Slf4j
@Spi("datasource-bean")
public class JdbcDispatcherProvider implements DispatcherProvider {

    /**
     * 每次轮询每个主题最多领取的条数。
     */
    private static final int BATCH_SIZE = 20;

    /**
     * 轮询间隔（毫秒）。
     */
    private static final long POLL_INTERVAL_MILLIS = 500L;

    /**
     * 领取后超过该时长仍未完成，视为消费者已崩溃，允许重新领取。
     */
    private static final long STALE_CLAIM_MILLIS = 5 * 60 * 1000L;

    private final DispatcherConfig config;

    private final Map<String, List<DispatcherDefinition>> definitions = new ConcurrentHashMap<>();

    private final String instanceId = UUID.randomUUID().toString();

    private final int maxRetries;

    private ScheduledExecutorService poller;

    private volatile boolean running;

    private volatile DataSource dataSource;

    /**
     * 创建分发器。
     *
     * @param config 分发配置（maxRetries 参与失败重试上限）
     */
    public JdbcDispatcherProvider(DispatcherConfig config) {
        this.config = config;
        this.maxRetries = Math.max(1, config.getMaxRetries());
    }

    @Override
    public void start() {
        dataSource();
        if (running) {
            return;
        }
        running = true;
        poller = new java.util.concurrent.ScheduledThreadPoolExecutor(1, r -> {
            Thread thread = new Thread(r, "queue-jdbc-poller-" + instanceId);
            thread.setDaemon(true);
            return thread;
        });
        poller.scheduleWithFixedDelay(this::pollSafely, POLL_INTERVAL_MILLIS, POLL_INTERVAL_MILLIS,
                TimeUnit.MILLISECONDS);
        log.info("[Dispatcher] datasource-bean 分发器已启动 instance={}", instanceId);
    }

    @Override
    public void publish(String topic, Object body) {
        byte[] payload;
        try {
            payload = Json.getMapper().writeValueAsBytes(body);
        } catch (Exception e) {
            throw new IllegalStateException("datasource-bean 消息序列化失败: " + topic, e);
        }
        String sql = "INSERT INTO sys_queue_message (id, topic, payload, headers, status, retry_count, "
                + "next_retry_at, created_at) VALUES (?, ?, ?, ?, 0, 0, ?, ?)";
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        try (Connection connection = dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setString(2, topic);
            statement.setBytes(3, payload);
            statement.setString(4, "{}");
            statement.setTimestamp(5, now);
            statement.setTimestamp(6, now);
            statement.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("datasource-bean 入队失败: " + topic, e);
        }
    }

    @Override
    public void subscribe(DispatcherDefinition definition) {
        if (definition == null || definition.getTopics() == null) {
            return;
        }
        for (String topic : definition.getTopics()) {
            definitions.computeIfAbsent(topic, key -> new CopyOnWriteArrayList<>()).add(definition);
        }
        start();
    }

    @Override
    public void unsubscribe(DispatcherDefinition definition) {
        if (definition == null) {
            return;
        }
        for (List<DispatcherDefinition> list : definitions.values()) {
            list.remove(definition);
        }
    }

    @Override
    public void close() {
        running = false;
        ScheduledExecutorService current = poller;
        if (current != null) {
            current.shutdownNow();
            poller = null;
        }
        definitions.clear();
        log.info("[Dispatcher] datasource-bean 分发器已关闭 instance={}", instanceId);
    }

    /**
     * 单轮轮询：每个主题领取一批、逐条投递。
     */
    private void pollSafely() {
        if (!running) {
            return;
        }
        try {
            recoverStale();
            for (Map.Entry<String, List<DispatcherDefinition>> entry : definitions.entrySet()) {
                List<DispatcherDefinition> handlers = entry.getValue();
                if (handlers.isEmpty()) {
                    continue;
                }
                for (String id : claim(entry.getKey(), BATCH_SIZE)) {
                    dispatchOne(id, handlers);
                }
            }
        } catch (Exception e) {
            log.warn("[Dispatcher] datasource-bean 轮询失败: {}", e.getMessage());
        }
    }

    /**
     * 回收崩溃实例遗留的「投递中」行：超过 5 分钟未完成则重置为待投递。
     */
    private void recoverStale() {
        String sql = "UPDATE sys_queue_message SET status = 0, consumer = NULL "
                + "WHERE status = 1 AND next_retry_at <= ?";
        try (Connection connection = dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setTimestamp(1, Timestamp.valueOf(
                    LocalDateTime.now().minusNanos(STALE_CLAIM_MILLIS * 1_000_000L)));
            int recovered = statement.executeUpdate();
            if (recovered > 0) {
                log.warn("[Dispatcher] datasource-bean 回收僵尸投递 {} 条", recovered);
            }
        } catch (Exception e) {
            log.warn("[Dispatcher] datasource-bean 回收僵尸投递失败: {}", e.getMessage());
        }
    }

    /**
     * 乐观领取：先查候选，再逐条 CAS 更新状态；更新成功才归本实例处理。
     *
     * @param topic 主题
     * @param limit 批量
     * @return 领取到的消息标识
     */
    private List<String> claim(String topic, int limit) throws Exception {
        List<String> ids = new ArrayList<>(limit);
        String select = "SELECT id FROM sys_queue_message WHERE topic = ? AND status = 0 "
                + "AND next_retry_at <= ? ORDER BY next_retry_at LIMIT ?";
        try (Connection connection = dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(select)) {
            statement.setString(1, topic);
            statement.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            statement.setInt(3, limit);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    ids.add(resultSet.getString(1));
                }
            }
        }
        List<String> claimed = new ArrayList<>(ids.size());
        // 领取即设置租约截止（now + STALE_CLAIM_MILLIS），避免 recoverStale 把正在处理的消息当僵尸回收。
        Timestamp leaseDeadline = Timestamp.valueOf(LocalDateTime.now().plusNanos(STALE_CLAIM_MILLIS * 1_000_000L));
        String update = "UPDATE sys_queue_message SET status = 1, consumer = ?, next_retry_at = ? "
                + "WHERE id = ? AND status = 0";
        try (Connection connection = dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(update)) {
            for (String id : ids) {
                statement.setString(1, instanceId);
                statement.setTimestamp(2, leaseDeadline);
                statement.setString(3, id);
                if (statement.executeUpdate() == 1) {
                    claimed.add(id);
                }
            }
        }
        return claimed;
    }

    /**
     * 投递一条已领取的消息。
     *
     * @param id       消息标识
     * @param handlers 该主题的订阅定义
     */
    private void dispatchOne(String id, List<DispatcherDefinition> handlers) {
        byte[] payload;
        int retryCount;
        try (Connection connection = dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT payload, retry_count FROM sys_queue_message WHERE id = ?")) {
            statement.setString(1, id);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return;
                }
                payload = resultSet.getBytes(1);
                retryCount = resultSet.getInt(2);
            }
        } catch (Exception e) {
            log.warn("[Dispatcher] datasource-bean 读取消息失败 id={}: {}", id, e.getMessage());
            return;
        }
        Object body;
        try {
            body = payload == null || payload.length == 0
                    ? null
                    : Json.getMapper().readValue(payload, Object.class);
        } catch (Exception e) {
            body = payload == null ? null : new String(payload, StandardCharsets.UTF_8);
        }
        // 按订阅者聚合确认：全部 ack 才完成，任一 nack 进入重试/死信。
        // 每个定义拿一个幂等子句柄，避免实现内部「先 nack 再抛异常」被重复计数。
        AtomicInteger pending = new AtomicInteger(handlers.size());
        AtomicBoolean failed = new AtomicBoolean();
        AtomicBoolean requeueRef = new AtomicBoolean(true);
        AtomicBoolean settled = new AtomicBoolean();
        Runnable finish = () -> {
            if (pending.decrementAndGet() > 0 || !settled.compareAndSet(false, true)) {
                return;
            }
            if (failed.get()) {
                fail(id, payload, retryCount + 1, requeueRef.get());
            } else {
                complete(id);
            }
        };
        for (DispatcherDefinition definition : handlers) {
            DispatchAcknowledgment child = new DispatchAcknowledgment() {
                private final AtomicBoolean done = new AtomicBoolean();

                @Override
                public void ack() {
                    if (done.compareAndSet(false, true)) {
                        finish.run();
                    }
                }

                @Override
                public void nack(boolean requeue) {
                    if (done.compareAndSet(false, true)) {
                        failed.set(true);
                        requeueRef.set(requeue);
                        finish.run();
                    }
                }
            };
            try {
                definition.dispatchAck(body, child);
            } catch (Exception e) {
                log.warn("[Dispatcher] datasource-bean 投递消息失败 id={}: {}", id, e.getMessage());
                // 实现可能已 nack 后再抛异常，子句柄的 done 保证不会重复结算。
                child.nack(true);
            }
        }
    }

    /**
     * 投递成功：仅当仍持有本实例租约时删除行。
     *
     * @param id 消息标识
     */
    private void complete(String id) {
        String sql = "DELETE FROM sys_queue_message WHERE id = ? AND consumer = ? AND status = 1";
        try (Connection connection = dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            statement.setString(2, instanceId);
            if (statement.executeUpdate() != 1) {
                log.warn("[Dispatcher] datasource-bean 完成消息跳过（租约已失效）id={}", id);
            }
        } catch (Exception e) {
            log.warn("[Dispatcher] datasource-bean 完成消息失败 id={}: {}", id, e.getMessage());
        }
    }

    /**
     * 投递失败：未达上限按退避重试，达到上限（或显式不重新入队）转死信并写入门户。
     * 只有仍持有本实例租约（consumer=本实例且 status=1）的更新才生效。
     *
     * @param id         消息标识
     * @param payload    消息体
     * @param retryCount 已重试次数
     * @param requeue    是否要求重新入队
     */
    private void fail(String id, byte[] payload, int retryCount, boolean requeue) {
        String reason = "消费失败";
        if (requeue && retryCount < maxRetries) {
            long delayMillis = Math.min(60_000L, 1_000L * (1L << Math.min(retryCount, 6)));
            Timestamp next = Timestamp.valueOf(LocalDateTime.now().plusNanos(delayMillis * 1_000_000L));
            String sql = "UPDATE sys_queue_message SET status = 0, retry_count = ?, next_retry_at = ?, "
                    + "consumer = NULL WHERE id = ? AND consumer = ? AND status = 1";
            int affected;
            try (Connection connection = dataSource().getConnection();
                 PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, retryCount);
                statement.setTimestamp(2, next);
                statement.setString(3, id);
                statement.setString(4, instanceId);
                affected = statement.executeUpdate();
            } catch (Exception e) {
                log.warn("[Dispatcher] datasource-bean 重试登记失败 id={}: {}", id, e.getMessage());
                return;
            }
            if (affected != 1) {
                log.warn("[Dispatcher] datasource-bean 重试登记跳过（租约已失效）id={}", id);
            }
            return;
        }
        int affected;
        try (Connection connection = dataSource().getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE sys_queue_message SET status = 3, retry_count = ?, acked_at = ?, consumer = NULL "
                             + "WHERE id = ? AND consumer = ? AND status = 1")) {
            statement.setInt(1, retryCount);
            statement.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            statement.setString(3, id);
            statement.setString(4, instanceId);
            affected = statement.executeUpdate();
        } catch (Exception e) {
            log.warn("[Dispatcher] datasource-bean 死信登记失败 id={}: {}", id, e.getMessage());
            return;
        }
        if (affected != 1) {
            log.warn("[Dispatcher] datasource-bean 死信登记跳过（租约已失效）id={}", id);
            return;
        }
        try {
            DeadLetterPortal.store().save(new DeadLetterRecord(
                    id, "datasource:" + id, "", payload, Map.of(),
                    retryCount, reason, LocalDateTime.now(), "datasource-bean"));
        } catch (Exception e) {
            log.warn("[Dispatcher] datasource-bean 写死信门户失败 id={}: {}", id, e.getMessage());
        }
        log.warn("[Dispatcher] datasource-bean 消息转死信 id={} retries={} reason={}", id, retryCount, reason);
    }

    /**
     * 取宿主 DataSource。
     *
     * @return 数据源
     */
    private DataSource dataSource() {
        DataSource current = dataSource;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (dataSource != null) {
                return dataSource;
            }
            ApplicationContext context = SpringBeanUtils.getApplicationContext();
            if (context == null) {
                throw new IllegalStateException("datasource-bean 需要 Spring 应用上下文");
            }
            DataSource bean = context.getBeanProvider(DataSource.class).getIfAvailable();
            if (bean == null) {
                throw new IllegalStateException("datasource-bean 需要宿主提供 DataSource Bean");
            }
            dataSource = bean;
            return dataSource;
        }
    }

    /**
     * 当前实例标识（测试用）。
     *
     * @return 实例标识
     */
    public String instanceId() {
        return instanceId;
    }
}
