package com.chua.starter.logger.store;

import com.chua.datasource.support.kv.JdbcKvEngine;
import com.chua.starter.logger.event.LoggerEvent;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;

/** MySQL JDBC 生命周期存储；行锁支持多个服务实例，状态不进入客户端维度的堆缓存。 */
@Slf4j
public final class JdbcLoggerTraceStateStore implements LoggerTraceStateStore {
    private static final String RATE = "sys_logger_sdk_rate";
    private static final String TRACE = "sys_logger_sdk_trace";
    private final KvLoggerEventStore events;
    private final JdbcKvEngine jdbc;
    private final AtomicLong lastCleanup = new AtomicLong();
    private volatile boolean initialized;

    /** 非 JDBC 日志引擎传 null，调用接口时明确报告不可用。 */
    public JdbcLoggerTraceStateStore(KvLoggerEventStore events) {
        this.events = events;
        this.jdbc = events == null ? null : events.jdbcEngine();
    }

    @Override
    public <T> T transaction(Function<Transaction, T> work) {
        initialize();
        cleanup();
        Map<String, Integer> committedEps = new HashMap<>();
        T result = null;
        boolean committed = false;
        try (Connection connection = jdbc.openConnection()) {
            connection.setAutoCommit(false);
            try {
                result = work.apply(new JdbcTransaction(connection, committedEps));
                connection.commit();
                committed = true;
            } catch (RuntimeException | SQLException e) {
                try { connection.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
                if (e instanceof ResponseStatusException status) { throw status; }
                throw unavailable(e);
            }
        } catch (SQLException e) {
            // commit 已返回成功时，close 异常不能让调用方误以为事务失败并重试。
            if (!committed) { throw unavailable(e); }
            log.warn("SDK trace JDBC 事务已提交，但连接关闭失败", e);
        }
        events.writeCommittedEps(committedEps);
        return result;
    }

    /** DDL 必须在事务前执行，避免 MySQL 隐式提交破坏阶段与事件的原子性。 */
    private synchronized void initialize() {
        if (jdbc == null) { throw unavailable(null); }
        if (initialized) { return; }
        try (Connection connection = jdbc.openConnection(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + RATE + " ("
                    + "rate_key CHAR(64) PRIMARY KEY, user_id VARCHAR(256) NOT NULL, app VARCHAR(128) NOT NULL, "
                    + "category VARCHAR(16) NOT NULL, "
                    + "window_start BIGINT NOT NULL, request_count INT NOT NULL, blocked_until BIGINT NOT NULL, "
                    + "updated_at BIGINT NOT NULL, INDEX ix_logger_blocked(blocked_until), "
                    + "INDEX ix_logger_rate_updated(updated_at), INDEX ix_logger_rate_app(app), "
                    + "INDEX ix_logger_rate_user(user_id), INDEX ix_logger_rate_category(category), "
                    + "UNIQUE KEY ux_logger_sdk_identity(user_id,app,category)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin");
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + TRACE + " ("
                    + "trace_id CHAR(32) PRIMARY KEY, user_id VARCHAR(256) NOT NULL, app VARCHAR(128) NOT NULL, "
                    + "created_at BIGINT NOT NULL, expires_at BIGINT NOT NULL, phases INT NOT NULL, "
                    + "INDEX ix_logger_trace_expiry(expires_at)) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin");
            // CREATE TABLE IF NOT EXISTS 不会给历史表补字段；旧版本频控表没有 category，
            // 默认归入 trace，保留历史 rate_key 与封锁期限，由身份唯一约束命中旧行。
            ensureRateCategory(connection);
            ensureRateIdentity(connection);
            initialized = true;
        } catch (SQLException | RuntimeException e) {
            throw unavailable(e);
        }
    }

    private static void ensureRateCategory(Connection connection) throws SQLException {
        if (hasRateCategory(connection)) {
            return;
        }
        try (Statement alter = connection.createStatement()) {
            alter.executeUpdate("ALTER TABLE " + RATE
                    + " ADD COLUMN category VARCHAR(16) NOT NULL DEFAULT 'trace' AFTER app");
        } catch (SQLException e) {
            // 多个应用实例可能同时完成历史表迁移；另一实例已加列时视为成功。
            if (!hasRateCategory(connection)) {
                throw e;
            }
        }
    }

    private static boolean hasRateCategory(Connection connection) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() "
                        + "AND table_name=? AND column_name='category'")) {
            query.setString(1, RATE);
            try (ResultSet result = query.executeQuery()) {
                return result.next() && result.getInt(1) > 0;
            }
        }
    }

    /** 历史键不重写；若历史数据已有重复身份，迁移失败并返回 503，禁止丢弃封锁记录。 */
    private static void ensureRateIdentity(Connection connection) throws SQLException {
        IndexDefinition index = rateIdentityIndex(connection);
        if (index != null && index.unique() && "user_id,app,category".equals(index.columns())) {
            return;
        }
        String migration;
        if (index == null) {
            migration = "ADD UNIQUE KEY ux_logger_sdk_identity(user_id,app,category)";
        } else if (index.unique() && "user_id,app".equals(index.columns())) {
            // 旧版按用户+应用唯一；类别拆分后必须替换索引，否则 ingest 无法创建独立频控行。
            migration = "DROP INDEX ux_logger_sdk_identity, "
                    + "ADD UNIQUE KEY ux_logger_sdk_identity(user_id,app,category)";
        } else {
            throw new SQLException("Unexpected ux_logger_sdk_identity index definition: " + index);
        }
        try (Statement alter = connection.createStatement()) {
            alter.executeUpdate("ALTER TABLE " + RATE + " " + migration);
        } catch (SQLException e) {
            if (!hasRateIdentity(connection)) {
                throw e;
            }
        }
    }

    private static boolean hasRateIdentity(Connection connection) throws SQLException {
        IndexDefinition index = rateIdentityIndex(connection);
        return index != null && index.unique() && "user_id,app,category".equals(index.columns());
    }

    private static IndexDefinition rateIdentityIndex(Connection connection) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index), MAX(non_unique) "
                        + "FROM information_schema.statistics WHERE table_schema=DATABASE() "
                        + "AND table_name=? AND index_name='ux_logger_sdk_identity'")) {
            query.setString(1, RATE);
            try (ResultSet result = query.executeQuery()) {
                if (!result.next() || result.getString(1) == null) {
                    return null;
                }
                return new IndexDefinition(result.getString(1), result.getInt(2) == 0);
            }
        }
    }

    private record IndexDefinition(String columns, boolean unique) { }

    /** 每次至多删除两批各 500 行，无全量读取和按身份增长的内存集合。 */
    private void cleanup() {
        long now = System.currentTimeMillis();
        long previous = lastCleanup.get();
        if (now - previous < 60_000 || !lastCleanup.compareAndSet(previous, now)) { return; }
        try (Connection c = jdbc.openConnection()) {
            execute(c, "DELETE FROM " + TRACE + " WHERE expires_at <= ? LIMIT 500", now);
            execute(c, "DELETE FROM " + RATE + " WHERE updated_at < ? AND blocked_until <= ? LIMIT 500",
                    now - 3_600_000, now);
        } catch (SQLException | RuntimeException e) {
            lastCleanup.compareAndSet(now, previous);
            throw unavailable(e);
        }
    }

    @Override
    public List<RateState> findBlocked(long now, int limit) {
        initialize();
        try (Connection c = jdbc.openConnection(); PreparedStatement ps = c.prepareStatement(
                "SELECT user_id, app, category, window_start, request_count, blocked_until, updated_at FROM "
                        + RATE + " WHERE blocked_until > ? ORDER BY blocked_until, rate_key LIMIT ?")) {
            ps.setLong(1, now);
            ps.setInt(2, Math.max(1, Math.min(limit, 500)));
            try (ResultSet rs = ps.executeQuery()) {
                List<RateState> result = new ArrayList<>();
                while (rs.next()) { result.add(rate(rs)); }
                return List.copyOf(result);
            }
        } catch (SQLException e) { throw unavailable(e); }
    }

    @Override
    public int clearBlocked(String scope, String value, long now) {
        String column = switch (scope) {
            case "app" -> "app";
            case "user" -> "user_id";
            default -> throw new IllegalArgumentException("Invalid unblock scope");
        };
        return transaction(tx -> execute(((JdbcTransaction) tx).connection,
                "UPDATE " + RATE + " SET blocked_until=0, request_count=0, window_start=0, updated_at=? WHERE "
                        + column + "=? AND blocked_until>?", now, value, now));
    }

    private final class JdbcTransaction implements Transaction {
        private final Connection connection;
        private final Map<String, Integer> committedEps;
        private JdbcTransaction(Connection connection, Map<String, Integer> committedEps) {
            this.connection = connection;
            this.committedEps = committedEps;
        }

        @Override
        public RateState lockRate(String userId, String app, String category, long now) {
            String key = rateKey(userId, app, category);
            // 先用唯一约束串行化首次建行，避免两个空查询各持 gap lock 后再插入死锁。
            // 命中历史身份时只锁旧行，不更新旧 rate_key、窗口或 blocked_until。
            execute(connection, "INSERT INTO " + RATE + " (rate_key,user_id,app,category,window_start,request_count,blocked_until,updated_at) "
                    + "VALUES (?,?,?,?,0,0,0,?) ON DUPLICATE KEY UPDATE rate_key=rate_key", key, userId, app, category, now);
            RateState state = selectRate(userId, app, category);
            if (state == null) { throw unavailable(null); }
            return state;
        }

        @Override
        public void saveRate(RateState state) {
            execute(connection, "UPDATE " + RATE + " SET window_start=?,request_count=?,blocked_until=?,updated_at=? WHERE user_id=? AND app=? AND category=?",
                    state.windowStart(), state.count(), state.blockedUntil(), state.updatedAt(),
                    state.userId(), state.app(), state.category());
        }

        private RateState selectRate(String userId, String app, String category) {
            try (PreparedStatement ps = connection.prepareStatement("SELECT user_id,app,category,window_start,request_count,blocked_until,updated_at FROM "
                    + RATE + " WHERE user_id=? AND app=? AND category=? FOR UPDATE")) {
                ps.setString(1, userId);
                ps.setString(2, app);
                ps.setString(3, category);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rate(rs) : null;
                }
            } catch (SQLException e) { throw unavailable(e); }
        }

        @Override
        public TraceState lockTrace(String traceId) {
            try (PreparedStatement ps = connection.prepareStatement("SELECT trace_id,user_id,app,created_at,expires_at,phases FROM "
                    + TRACE + " WHERE trace_id=? FOR UPDATE")) {
                ps.setString(1, traceId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? new TraceState(rs.getString(1), rs.getString(2), rs.getString(3),
                            rs.getLong(4), rs.getLong(5), rs.getInt(6)) : null;
                }
            } catch (SQLException e) { throw unavailable(e); }
        }

        @Override
        public void createTrace(TraceState state) {
            execute(connection, "INSERT INTO " + TRACE + " (trace_id,user_id,app,created_at,expires_at,phases) VALUES (?,?,?,?,?,?)",
                    state.traceId(), state.userId(), state.app(), state.createdAt(), state.expiresAt(), state.phases());
        }

        @Override
        public void updateTracePhases(String traceId, int phases) {
            execute(connection, "UPDATE " + TRACE + " SET phases=? WHERE trace_id=?", phases, traceId);
        }

        @Override
        public void append(LoggerEvent event) {
            events.append(connection, event);
            committedEps.merge(String.valueOf(event.getApp()), 1, Integer::sum);
        }
    }

    private static RateState rate(ResultSet rs) throws SQLException {
        return new RateState(rs.getString(1), rs.getString(2), rs.getString(3), rs.getLong(4),
                rs.getInt(5), rs.getLong(6), rs.getLong(7));
    }

    private static String rateKey(String userId, String app, String category) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((userId.length() + ":" + userId + app.length() + ":" + app + category)
                            .getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static int execute(Connection c, String sql, Object... values) {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) { ps.setObject(i + 1, values[i]); }
            return ps.executeUpdate();
        } catch (SQLException e) { throw unavailable(e); }
    }

    private static ResponseStatusException unavailable(Throwable cause) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "SDK trace 需要可用的 JDBC 日志持久化事务（datasource-bean / MySQL）", cause);
    }
}
