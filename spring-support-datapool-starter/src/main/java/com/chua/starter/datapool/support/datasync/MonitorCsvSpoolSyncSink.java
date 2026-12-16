package com.chua.starter.datapool.support.datasync;

import com.chua.common.support.database.JdbcUtils;
import com.chua.datasource.support.csv.JdbcCsvLoader;
import com.chua.datasource.support.csv.JdbcCsvLoaders;
import com.chua.datasource.support.csv.JdbcCsvSpooler;
import com.chua.datasource.support.csv.JdbcCsvTarget;
import com.chua.datasync.agent.support.DataSyncAgentSink;
import com.chua.datasync.agent.support.model.Direction;
import com.chua.datasync.agent.support.model.Directional;
import com.chua.starter.datapool.support.model.DatasourceJdbcInfo;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Consumer;

/**
 * 全量同步的「文件导入」通道 Sink：数据先落成 CSV 分段，再按段直灌目标库。
 *
 * <p>与 {@link MonitorJdbcSyncSink} 的差别只在写入端：</p>
 * <ul>
 *   <li>普通通道逐批 {@code addBatch} 走 JDBC 参数绑定；本通道把每 {@code rowsPerFile} 行
 *       写成一个 CSV 分段，再交给方言的原生装载（{@code LOAD DATA} / {@code COPY} / {@code CSVREAD}），
 *       少一次参数绑定往返、百万行级明显更快；</li>
 *   <li><b>每段立刻导入</b>，不等全量导出完：大表首段落库后即可在目标表看到数据，
 *       内存占用只与段大小有关；</li>
 *   <li>导入失败的分段文件保留在分段目录里，可重试（{@link JdbcCsvSpooler#importPending()}），
 *       错误原文进同步日志。</li>
 * </ul>
 *
 * <p><b>只用于全量 + 追加/覆盖</b>：CSV 直灌没有「按主键更新已存在行」的语义，
 * 增量、CDC、UPSERT/REPLACE 必须走普通通道（调用方在保存期已拦）。</p>
 *
 * @author CH
 * @since 4.0.0.44
 */
@Slf4j
public class MonitorCsvSpoolSyncSink implements DataSyncAgentSink, Directional {

    /**
     * Sink 标识
     */
    private final String sinkId;

    /**
     * 目标库连接信息
     */
    private final DatasourceJdbcInfo target;

    /**
     * 目标表名（不带引号，可带一段 {@code 库.表}）
     */
    private final String targetTable;

    /**
     * 目标列清单（CSV 表头顺序）
     */
    private final List<String> targetColumns;

    /**
     * 每段行数
     */
    private final int rowsPerFile;

    /**
     * 是否先清空目标表
     */
    private final boolean overwriteFirst;

    /**
     * 分段目录的父目录（为空时用系统临时目录）
     */
    private final Path spoolRoot;

    /**
     * 同步日志出口（可为 null）
     */
    private final Consumer<String> runLog;

    /**
     * 构造文件导入通道 Sink。
     *
     * @param sinkId         Sink 标识（写入分段目录名用）
     * @param target         目标库连接信息
     * @param targetTable    目标表名（不带引号，可带一段 {@code 库.表}）
     * @param targetColumns  目标列清单（与写入行键一致）
     * @param rowsPerFile    每段行数，小于 1 按 1 处理
     * @param overwriteFirst 是否先清空目标表（OVERWRITE 模式）
     * @param spoolRoot      分段目录父目录，可为 null（回落系统临时目录）
     * @param runLog         日志出口，可为 null
     */
    public MonitorCsvSpoolSyncSink(String sinkId, DatasourceJdbcInfo target, String targetTable,
                                   List<String> targetColumns, int rowsPerFile, boolean overwriteFirst,
                                   Path spoolRoot, Consumer<String> runLog) {
        this.sinkId = sinkId;
        this.target = target;
        this.targetTable = targetTable;
        this.targetColumns = List.copyOf(targetColumns);
        this.rowsPerFile = Math.max(1, rowsPerFile);
        this.overwriteFirst = overwriteFirst;
        this.spoolRoot = spoolRoot;
        this.runLog = runLog;
    }

    @Override
    public String sinkId() {
        return sinkId;
    }

    @Override
    public Direction direction() {
        return Direction.OUTPUT;
    }

    /**
     * 引擎契约入口：阻塞式写入，异常只记日志（引擎不允许向外抛）。
     *
     * @param data 待写入的数据流
     */
    @Override
    public void write(Flux<Map<String, Object>> data) {
        try {
            long written = writeStream(data);
            log.info("[sync-csv-sink] 写入完成 sinkId={}, rows={}", sinkId, written);
        } catch (Exception e) {
            log.error("[sync-csv-sink] 写入失败 sinkId={}, table={}", sinkId, targetTable, e);
        }
    }

    /**
     * 流式写入：按段落盘并按段导入，返回累计导入行数。
     *
     * @param data 待写入的数据流
     * @return 累计导入行数
     * @throws Exception 方言不支持、清空失败或导入失败（失败分段保留在目录里）
     */
    public long writeStream(Flux<Map<String, Object>> data) throws Exception {
        JdbcCsvTarget csvTarget = new JdbcCsvTarget(target.url(), target.username(),
                target.password(), target.driverClassName());
        JdbcCsvLoader loader = JdbcCsvLoaders.find(csvTarget);
        if (loader == null) {
            throw new IllegalStateException("目标库方言暂不支持文件导入（" + target.url()
                    + "），请改用普通写入通道");
        }
        Path directory = spoolDirectory();
        if (overwriteFirst) {
            truncateTarget();
        }
        long written;
        try (JdbcCsvSpooler spooler = new JdbcCsvSpooler(loader, csvTarget, targetTable,
                targetColumns, directory, rowsPerFile, "UTF-8")) {
            logStep("文件导入通道：分段目录 " + directory + "，每段 " + rowsPerFile + " 行，方言 " + loader.name());
            int lastParts = 0;
            for (Map<String, Object> row : data.toIterable()) {
                spooler.append(row);
                if (spooler.partsImported() > lastParts) {
                    lastParts = spooler.partsImported();
                    logStep("导入第 " + lastParts + " 段，累计 " + spooler.importedRows() + " 行");
                }
            }
            written = spooler.finish();
            logStep("写入完成：共 " + spooler.partsImported() + " 段，导入 " + written + " 行");
        }
        deleteEmptyDirectory(directory);
        return written;
    }

    /**
     * 计算本次同步的分段目录：父目录下按 Sink 标识与时间戳隔离，避免并发任务互相覆盖。
     *
     * @return 分段目录
     * @throws Exception 目录创建失败
     */
    private Path spoolDirectory() throws Exception {
        Path root = spoolRoot != null ? spoolRoot : Path.of(System.getProperty("java.io.tmpdir"), "datapool-csv-spool");
        Path directory = root.resolve("sync-" + sinkId + "-" + System.currentTimeMillis());
        Files.createDirectories(directory);
        return directory;
    }

    /**
     * OVERWRITE：清空目标表。
     *
     * <p>大表上 {@code DELETE} 会逐行写回滚段，比装载本身还慢；这里用 {@code TRUNCATE}
     * （DDL、隐式提交、不可回滚），语义正是「全量覆盖」。</p>
     *
     * @throws SQLException 清空失败
     */
    private void truncateTarget() throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", target.username() == null ? "" : target.username());
        props.setProperty("password", target.password() == null ? "" : target.password());
        String quoted = SyncJdbcSupport.quoteTable(targetTable);
        try (Connection connection = JdbcUtils.getConnection(target.url(), props);
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("TRUNCATE TABLE " + quoted);
        }
        logStep("OVERWRITE 已清空目标表 " + targetTable + "（TRUNCATE，不可回滚）");
    }

    /**
     * 导入成功后清掉空的段目录；还有遗留分段时保留并记录路径，便于重试。
     *
     * @param directory 分段目录
     */
    private void deleteEmptyDirectory(Path directory) {
        try (var files = Files.list(directory)) {
            if (files.findAny().isPresent()) {
                logStep("分段目录仍有未导入文件，已保留供重试：" + directory);
                return;
            }
        } catch (Exception e) {
            log.warn("[sync-csv-sink] 检查分段目录失败: {}", e.getMessage());
            return;
        }
        try {
            Files.deleteIfExists(directory);
        } catch (Exception e) {
            log.warn("[sync-csv-sink] 删除空分段目录失败: {}", e.getMessage());
        }
    }

    /**
     * 记录一条同步日志；没有日志出口时静默。
     *
     * @param message 日志内容
     */
    private void logStep(String message) {
        if (runLog != null) {
            runLog.accept(message);
        }
    }

    @Override
    public void close() {
        // 连接按次获取并在 try-with-resources 中关闭，本 Sink 不持有连接池
    }
}
