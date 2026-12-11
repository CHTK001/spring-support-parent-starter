package com.chua.starter.datapool.support.datasync;

import com.chua.starter.datapool.support.model.DatasourceJdbcInfo;
import com.chua.starter.datapool.support.model.SyncFieldMappingVO;
import lombok.extern.slf4j.Slf4j;

import java.sql.Connection;
import com.chua.common.support.database.JdbcUtils;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.function.Consumer;

/**
 * CDC 行变更写入器：把 binlog 行事件按字段映射落到目标表。
 *
 * <p><b>为什么不能复用 {@link MonitorJdbcSyncSink}</b>：它只支持一种写语句（INSERT / REPLACE /
 * UPSERT）和一次性清空，<b>没有按主键删除的能力</b>。而 CDC 的 {@code DELETE} 事件只带被删行的
 * 旧像，必须按主键精确删除；{@code UPDATE} 改了主键时也要先删旧行再写新行，否则旧主键会留下幽灵行。</p>
 *
 * <p><b>写入语义</b>：</p>
 * <ul>
 *   <li>INSERT / UPDATE 走 {@code REPLACE INTO}：CDC 是<b>至少一次</b>投递（断点按批回写，
 *       重启最坏重复消费），幂等写入才能安全重放。目标表必须有主键或唯一键，否则 REPLACE
 *       会退化成追加、产生重复行——执行前已由调用方校验。</li>
 *   <li>DELETE 走 {@code DELETE FROM 表 WHERE 主键...}，主键列取自目标表元数据。</li>
 * </ul>
 *
 * <p><b>顺序必须按事件原序</b>：同一批里可能先 INSERT 再 DELETE 同一行，若把删除和写入分成两轮
 * 执行（先删后写），删除会因为行还没写进去而匹配 0 行，最终留下本该删掉的行。因此缓冲是
 * 「有序操作列表」，执行时只把<b>相邻同类</b>操作合并成一次批量提交（2026-12-09 端到端探针实测
 * 捕获此缺陷）。</p>
 *
 * <p><b>计数口径</b>：写入/删除行数取 JDBC 返回的真实影响行数（删除匹配 0 行记 0），
 * 不把「语句执行成功」当成「删掉了行」。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class CdcRowApplier implements AutoCloseable {

    /**
     * 写入器标识（日志与排障用）
     */
    private final String sinkId;

    /**
     * 目标库连接三元组
     */
    private final DatasourceJdbcInfo target;

    /**
     * 已引用的目标表名
     */
    private final String quotedTable;

    /**
     * 字段映射（源列 → 目标列），顺序决定写入语句的占位符顺序
     */
    private final List<SyncFieldMappingVO> mapping;

    /**
     * 目标主键列（用于删除）
     */
    private final List<String> keyTargetColumns;

    /**
     * 目标主键列（小写） → 源列名
     */
    private final Map<String, String> keyTargetToSource;

    /**
     * 批量提交条数
     */
    private final int batchSize;

    /**
     * 逐条变更日志的上限：超过后只记合计，避免大规模变更把单次执行的日志预算耗尽
     */
    private static final int MAX_EVENT_LOG_LINES = 200;

    /**
     * 数据变化步骤日志出口（可为 null：探针/引擎路径不写控制台同步日志）
     */
    private final Consumer<String> runLog;

    /**
     * 已逐条记录的变更事件数
     */
    private int loggedEvents = 0;

    /**
     * 因超出上限未逐条记录的变更事件数
     */
    private long suppressedEvents = 0L;

    /**
     * 写入语句（REPLACE INTO）
     */
    private final String writeSql;

    /**
     * 删除语句（DELETE FROM ... WHERE 主键；主键缺失时为 null）
     */
    private final String deleteSql;

    /**
     * 目标库连接（首次写入时建立）
     */
    private Connection connection;

    /**
     * 有序待提交操作
     */
    private final List<PendingOp> pending = new ArrayList<>();

    /**
     * 已提交写入行数（真实影响行数）
     */
    private long writtenRows = 0L;

    /**
     * 已提交删除行数（真实影响行数）
     */
    private long deletedRows = 0L;

    /**
     * 因主键缺失被跳过的删除事件数（正常配置下恒为 0）
     */
    private long skippedDeletes = 0L;

    /**
     * 构造 CDC 行写入器。
     *
     * @param sinkId           写入器标识
     * @param target           目标库连接三元组
     * @param quotedTable      已引用的目标表名
     * @param mapping          字段映射（源列 → 目标列）
     * @param keyTargetColumns 目标主键列（必须都在 mapping 的目标列里）
     * @param batchSize        批量提交条数，小于 1 时按 1 处理
     */
    public CdcRowApplier(String sinkId, DatasourceJdbcInfo target, String quotedTable,
                         List<SyncFieldMappingVO> mapping, List<String> keyTargetColumns, int batchSize) {
        this(sinkId, target, quotedTable, mapping, keyTargetColumns, batchSize, null);
    }

    /**
     * 构造 CDC 行写入器，并把增删改步骤写到同步日志。
     *
     * @param sinkId           写入器标识
     * @param target           目标库连接三元组
     * @param quotedTable      已引用的目标表名
     * @param mapping          字段映射（源列 → 目标列）
     * @param keyTargetColumns 目标主键列（必须都在 mapping 的目标列里）
     * @param batchSize        批量提交条数，小于 1 时按 1 处理
     * @param runLog           日志出口（可为 null；非 null 时逐条记录增删改与批量提交）
     */
    public CdcRowApplier(String sinkId, DatasourceJdbcInfo target, String quotedTable,
                         List<SyncFieldMappingVO> mapping, List<String> keyTargetColumns, int batchSize,
                         Consumer<String> runLog) {
        this.sinkId = sinkId;
        this.target = target;
        this.quotedTable = quotedTable;
        this.mapping = List.copyOf(mapping);
        this.keyTargetColumns = List.copyOf(keyTargetColumns);
        this.batchSize = Math.max(1, batchSize);
        this.runLog = runLog;
        this.writeSql = buildReplaceSql(quotedTable, this.mapping);
        this.keyTargetToSource = new HashMap<>(Math.max(4, this.keyTargetColumns.size() * 2));
        for (String key : this.keyTargetColumns) {
            for (SyncFieldMappingVO item : this.mapping) {
                if (item.target().equalsIgnoreCase(key)) {
                    this.keyTargetToSource.put(key.toLowerCase(Locale.ROOT), item.source());
                    break;
                }
            }
        }
        this.deleteSql = buildDeleteSql(quotedTable, this.keyTargetColumns);
    }

    /**
     * 写入一行（INSERT / UPDATE 事件的新像）。
     *
     * @param sourceRow 源列名 → 值
     * @throws SQLException 批量提交失败
     */
    public void upsert(Map<String, Object> sourceRow) throws SQLException {
        if (sourceRow == null || sourceRow.isEmpty()) {
            return;
        }
        Map<String, Object> row = normalize(sourceRow);
        Object[] values = new Object[mapping.size()];
        for (int i = 0; i < mapping.size(); i++) {
            values[i] = row.get(mapping.get(i).source().toLowerCase(Locale.ROOT));
        }
        logEvent("写入", row);
        pending.add(new PendingOp(false, values));
        if (pending.size() >= batchSize) {
            flush();
        }
    }

    /**
     * 删除一行（DELETE 事件，或 UPDATE 事件的旧像）。
     *
     * @param sourceRow 源列名 → 值
     * @throws SQLException 批量提交失败
     */
    public void delete(Map<String, Object> sourceRow) throws SQLException {
        if (sourceRow == null || sourceRow.isEmpty()) {
            return;
        }
        if (deleteSql == null) {
            skippedDeletes++;
            logStep("CDC 跳过删除 " + quotedTable + "：目标表没有主键列，无法按主键删除");
            log.warn("[cdc-sink] 目标表没有主键列，跳过删除事件 sinkId={}, table={}", sinkId, quotedTable);
            return;
        }
        Map<String, Object> row = normalize(sourceRow);
        Object[] values = new Object[keyTargetColumns.size()];
        for (int i = 0; i < keyTargetColumns.size(); i++) {
            String sourceKey = keyTargetToSource.get(keyTargetColumns.get(i).toLowerCase(Locale.ROOT));
            if (sourceKey == null) {
                skippedDeletes++;
                logStep("CDC 跳过删除 " + quotedTable + "：主键列「" + keyTargetColumns.get(i)
                        + "」不在字段映射里");
                return;
            }
            values[i] = row.get(sourceKey.toLowerCase(Locale.ROOT));
        }
        logEvent("删除", row);
        pending.add(new PendingOp(true, values));
        if (pending.size() >= batchSize) {
            flush();
        }
    }

    /**
     * 提交当前缓冲，严格按加入顺序执行（只把相邻同类操作合并成批量提交）。
     *
     * @throws SQLException 写入或提交失败
     */
    public void flush() throws SQLException {
        if (pending.isEmpty()) {
            return;
        }
        long writtenBefore = writtenRows;
        long deletedBefore = deletedRows;
        int opCount = pending.size();
        Connection conn = connection();
        boolean previousAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        PreparedStatement deletePs = null;
        PreparedStatement writePs = null;
        int batchedDeletes = 0;
        int batchedWrites = 0;
        try {
            for (PendingOp op : pending) {
                if (op.delete()) {
                    if (writePs != null && batchedWrites > 0) {
                        writtenRows += drain(writePs);
                        batchedWrites = 0;
                    }
                    if (deletePs == null) {
                        deletePs = conn.prepareStatement(deleteSql);
                    }
                    bind(deletePs, op.values());
                    deletePs.addBatch();
                    batchedDeletes++;
                } else {
                    if (deletePs != null && batchedDeletes > 0) {
                        deletedRows += drain(deletePs);
                        batchedDeletes = 0;
                    }
                    if (writePs == null) {
                        writePs = conn.prepareStatement(writeSql);
                    }
                    bind(writePs, op.values());
                    writePs.addBatch();
                    batchedWrites++;
                }
            }
            if (deletePs != null && batchedDeletes > 0) {
                deletedRows += drain(deletePs);
            }
            if (writePs != null && batchedWrites > 0) {
                writtenRows += drain(writePs);
            }
            conn.commit();
            logStep("CDC 批量提交 " + quotedTable + "：" + opCount + " 个变更 → 写入 "
                    + (writtenRows - writtenBefore) + " 行 / 删除 " + (deletedRows - deletedBefore)
                    + " 行（累计 写 " + writtenRows + " / 删 " + deletedRows + "）");
        } catch (SQLException e) {
            try {
                conn.rollback();
            } catch (SQLException rollbackError) {
                log.debug("[cdc-sink] 回滚失败 sinkId={}: {}", sinkId, rollbackError.getMessage());
            }
            throw e;
        } finally {
            closeQuietly(deletePs);
            closeQuietly(writePs);
            pending.clear();
            conn.setAutoCommit(previousAutoCommit);
        }
    }

    /**
     * 已提交写入行数。
     *
     * @return 写入（REPLACE）影响行数
     */
    public long getWrittenRows() {
        return writtenRows;
    }

    /**
     * 已提交删除行数。
     *
     * @return 删除影响行数
     */
    public long getDeletedRows() {
        return deletedRows;
    }

    /**
     * 因主键缺失被跳过的删除事件数。
     *
     * @return 跳过数
     */
    public long getSkippedDeletes() {
        return skippedDeletes;
    }

    /**
     * 关闭前把剩余缓冲刷出去并释放连接。
     */
    @Override
    public void close() {
        try {
            flush();
        } catch (SQLException e) {
            log.error("[cdc-sink] 收尾提交失败 sinkId={}, table={}: {}", sinkId, quotedTable, e.getMessage(), e);
        } finally {
            if (suppressedEvents > 0L) {
                logStep("CDC 另有 " + suppressedEvents + " 个变更未逐条展开（单次最多逐条记录 "
                        + MAX_EVENT_LOG_LINES + " 个）");
            }
            Connection conn = connection;
            connection = null;
            if (conn != null) {
                try {
                    conn.close();
                } catch (SQLException e) {
                    log.debug("[cdc-sink] 关闭连接失败 sinkId={}: {}", sinkId, e.getMessage());
                }
            }
        }
    }

    /**
     * 执行一次批量提交并返回真实影响行数之和。
     *
     * <p>{@code Statement.SUCCESS_NO_INFO} 表示驱动不报告条数，按 1 条计；
     * 其余非负值直接相加（删除匹配 0 行就是 0，不能算成删掉了 1 行）。</p>
     *
     * @param ps 已 addBatch 的语句
     * @return 影响行数之和
     * @throws SQLException 批量提交失败
     */
    private static long drain(PreparedStatement ps) throws SQLException {
        int[] results = ps.executeBatch();
        long affected = 0L;
        for (int result : results) {
            if (result == Statement.EXECUTE_FAILED || result == 0) {
                continue;
            }
            affected += result == Statement.SUCCESS_NO_INFO || result < 0 ? 1L : result;
        }
        return affected;
    }

    /**
     * 记录一条 CDC 增/删步骤；超过上限后只计数，由 {@link #close()} 汇总。
     *
     * @param action 动作（写入 / 删除）
     * @param row    已小写键的行像
     */
    private void logEvent(String action, Map<String, Object> row) {
        if (runLog == null) {
            return;
        }
        if (loggedEvents >= MAX_EVENT_LOG_LINES) {
            suppressedEvents++;
            return;
        }
        loggedEvents++;
        String keys = describeKeys(row);
        runLog.accept("CDC " + action + " " + quotedTable + (keys.isEmpty() ? "" : "：" + keys));
    }

    /**
     * 用「主键列=值」描述一行，便于在同步日志里定位被增/删的具体行。
     *
     * @param row 已小写键的行像
     * @return 描述串；无主键映射或取不到值时为空串
     */
    private String describeKeys(Map<String, Object> row) {
        if (keyTargetColumns.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder(48);
        for (String key : keyTargetColumns) {
            String sourceKey = keyTargetToSource.get(key.toLowerCase(Locale.ROOT));
            if (sourceKey == null) {
                continue;
            }
            Object value = row.get(sourceKey.toLowerCase(Locale.ROOT));
            if (text.length() > 0) {
                text.append(", ");
            }
            text.append(key).append('=').append(abbreviate(value));
        }
        return text.toString();
    }

    /**
     * 主键值转文本并截断，避免长文本把日志行撑爆。
     *
     * @param value 主键值
     * @return 文本
     */
    private static String abbreviate(Object value) {
        if (value == null) {
            return "null";
        }
        String text = String.valueOf(value);
        return text.length() <= 64 ? text : text.substring(0, 64) + "…";
    }

    /**
     * 记录一条非逐行步骤（批量提交、跳过删除）；没有日志出口时静默。
     *
     * @param message 日志内容
     */
    private void logStep(String message) {
        if (runLog != null) {
            runLog.accept(message);
        }
    }

    /**
     * 绑定一组参数。
     *
     * @param ps     语句
     * @param values 参数
     * @throws SQLException 绑定失败
     */
    private static void bind(PreparedStatement ps, Object[] values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            ps.setObject(i + 1, values[i]);
        }
    }

    /**
     * 安静关闭语句。
     *
     * @param ps 语句，可为 null
     */
    private static void closeQuietly(PreparedStatement ps) {
        if (ps != null) {
            try {
                ps.close();
            } catch (SQLException e) {
                log.debug("[cdc-sink] 关闭语句失败: {}", e.getMessage());
            }
        }
    }

    /**
     * 取（或建立）目标库连接。
     *
     * @return 连接
     * @throws SQLException 建连失败
     */
    private Connection connection() throws SQLException {
        if (connection == null) {
            Properties props = new Properties();
            props.setProperty("user", target.username() == null ? "" : target.username());
            props.setProperty("password", target.password() == null ? "" : target.password());
            connection = JdbcUtils.getConnection(target.url(), props);
        }
        return connection;
    }

    /**
     * 行值键统一小写，避免源列大小写与映射书写不一致时取不到值。
     *
     * @param sourceRow 原始行
     * @return 键小写后的行
     */
    private static Map<String, Object> normalize(Map<String, Object> sourceRow) {
        Map<String, Object> row = new HashMap<>(Math.max(8, sourceRow.size() * 2));
        for (Map.Entry<String, Object> entry : sourceRow.entrySet()) {
            if (entry.getKey() != null) {
                row.put(entry.getKey().toLowerCase(Locale.ROOT), entry.getValue());
            }
        }
        return row;
    }

    /**
     * 构造 REPLACE 语句。
     *
     * @param quotedTable 已引用的目标表
     * @param mapping     字段映射
     * @return 语句
     */
    private static String buildReplaceSql(String quotedTable, List<SyncFieldMappingVO> mapping) {
        StringBuilder columns = new StringBuilder();
        StringBuilder holders = new StringBuilder();
        for (int i = 0; i < mapping.size(); i++) {
            if (i > 0) {
                columns.append(", ");
                holders.append(", ");
            }
            columns.append(SyncJdbcSupport.quoteColumn(mapping.get(i).target()));
            holders.append('?');
        }
        return "REPLACE INTO " + quotedTable + " (" + columns + ") VALUES (" + holders + ")";
    }

    /**
     * 构造按主键删除的语句。
     *
     * @param quotedTable 已引用的目标表
     * @param keyColumns  主键列
     * @return 语句；主键为空时返回 null
     */
    private static String buildDeleteSql(String quotedTable, List<String> keyColumns) {
        if (keyColumns.isEmpty()) {
            return null;
        }
        StringBuilder where = new StringBuilder();
        for (int i = 0; i < keyColumns.size(); i++) {
            if (i > 0) {
                where.append(" AND ");
            }
            where.append(SyncJdbcSupport.quoteColumn(keyColumns.get(i))).append(" = ?");
        }
        return "DELETE FROM " + quotedTable + " WHERE " + where;
    }

    /**
     * 一条待提交操作。
     *
     * @param delete 是否删除
     * @param values 参数
     */
    private record PendingOp(boolean delete, Object[] values) {
    }
}
