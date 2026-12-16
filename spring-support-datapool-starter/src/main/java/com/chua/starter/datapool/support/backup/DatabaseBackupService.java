package com.chua.starter.datapool.support.backup;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.lang.json.Json;
import com.chua.common.support.task.backup.BackupEvent;
import com.chua.common.support.task.backup.BackupHistoryStore;
import com.chua.common.support.task.backup.BackupListener;
import com.chua.common.support.task.backup.BackupManager;
import com.chua.common.support.task.backup.DatabaseProducts;
import com.chua.common.support.task.backup.DatabaseToolConfig;
import com.chua.common.support.task.backup.TableBackupConfig;
import com.chua.common.support.task.backup.BackupManifest;
import com.chua.common.support.task.backup.BackupResult;
import com.chua.common.support.task.backup.BackupVerifier;
import com.chua.common.support.task.backup.DatabaseBackupConfig;
import com.chua.common.support.task.backup.DatabaseRestoreConfig;
import com.chua.common.support.task.backup.DatabaseRestoreResult;
import com.chua.common.support.task.backup.RestoreEvent;
import com.chua.common.support.task.backup.RestoreListener;
import com.chua.common.support.task.backup.RestorePreflight;
import com.chua.common.support.utils.PathContainment;
import com.chua.starter.datapool.support.entity.MsBackupHistory;
import com.chua.starter.datapool.support.mapper.MsBackupHistoryMapper;
import com.chua.starter.datapool.support.model.DataSourceVO;
import com.chua.starter.datapool.support.model.DatasourceJdbcInfo;
import com.chua.starter.datapool.support.service.DatasourceService;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * 数据库备份中心服务。
 *
 * <p>能力门面是 utils 层 {@link BackupManager}（逻辑备份：导出建表语句 + 全量数据
 * INSERT 脚本）。本服务归属 {@code spring-support-datapool-starter}，负责编排：</p>
 * <ul>
 *   <li>支持宿主默认主数据源与同模块数据源中心已启用的 JDBC 数据源；</li>
 *   <li>备份/恢复在单线程工作池异步执行，同一时间只允许一个任务（防并发）；</li>
 *   <li>进度经 {@link BackupEventStreamRegistry} 以 SSE 实时推送（不依赖队列与 socket 组件）；</li>
 *   <li>备份审计记录经 {@link DbBackupHistoryStore} 落 {@code ms_backup_history} 表。</li>
 * </ul>
 *
 * <p>恢复是危险操作：必须显式确认（confirm=true），且删除备份文件的接口只允许
 * 清理备份目录内 {@code database-*} 与 {@code manifest.json}（与 utils 保留策略同口径），
 * 防止误删任意文件。</p>
 *
 * @author CH
 * @since 2026/11/24
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DatabaseBackupService {

    /**
     * 事件类型：备份
     */
    public static final String TYPE_BACKUP = "backup";

    /**
     * 事件类型：恢复
     */
    public static final String TYPE_RESTORE = "restore";

    /**
     * 归档子目录：被保留策略压缩过的历史备份落在这里（{@code archive/<批次名>.zip}）。
     */
    private static final String ARCHIVE_DIR = "archive";

    private final DatabaseBackupProperties properties;
    private final BackupDirSettings backupDirSettings;
    private final MsBackupHistoryMapper backupHistoryMapper;
    private final DbBackupHistoryStore dbBackupHistoryStore;
    private final BackupEventStreamRegistry eventStreamRegistry;
    private final DatasourceService datasourceService;
    private final ObjectProvider<DataSourceProperties> dataSourcePropertiesProvider;
    private final ObjectProvider<DataSource> dataSourceProvider;
    private final Environment environment;

    /**
     * 数据源操作日志的异步写入器（备份/恢复/预检的留痕）。
     */
    private final BackupOperLogRecorder operLogRecorder;

    /**
     * utils 备份门面（无状态，可复用）。
     */
    private final BackupManager backupManager = new BackupManager();

    /**
     * 任务互斥锁：同一时间只允许一个备份/恢复任务在执行。
     */
    private final AtomicBoolean running = new AtomicBoolean(false);

    /**
     * 当前任务状态快照（volatile，供 {@code /status} 读取与前端轮询兜底）。
     */
    private volatile Map<String, Object> currentStatus = Map.of("running", false);

    /**
     * 备份/恢复工作线程池：单线程串行执行，守护线程不阻塞 JVM 退出。
     */
    private ExecutorService executor;

    /**
     * 初始化工作线程池。
     */
    @PostConstruct
    public void init() {
        executor = new java.util.concurrent.ThreadPoolExecutor(
                1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
                new java.util.concurrent.LinkedBlockingQueue<>(), r -> {
            Thread thread = new Thread(r, "database-backup-worker");
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * 释放工作线程池。
     */
    @PreDestroy
    public void destroy() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    // ==================== 查询 ====================

    /**
     * 当前任务状态快照（含 SSE 订阅数）。
     *
     * @return 状态字段表
     */
    public Map<String, Object> status() {
        Map<String, Object> snapshot = new LinkedHashMap<>(currentStatus);
        snapshot.put("sseSubscribers", eventStreamRegistry.subscriberCount());
        return snapshot;
    }

    /**
     * 可备份目标列表：宿主默认主数据源 + 数据源中心已启用的 JDBC 数据源。
     *
     * @return 目标列表（首项恒为宿主默认库）
     */
    public List<BackupTarget> targets() {
        List<BackupTarget> result = new ArrayList<>();
        String defaultUrl = null;
        try {
            defaultUrl = resolveDefaultConnection()[0];
        } catch (Exception ignored) {
            // 宿主默认库未配置时仍返回占位项，available=false
        }
        BackupCapability defaultCapability = BackupCapability.inspect(defaultUrl, toolConfig(defaultUrl));
        result.add(new BackupTarget(
                "default",
                null,
                "默认主数据源",
                "default",
                extractDbName(defaultUrl),
                maskJdbcUrl(defaultUrl),
                true,
                defaultUrl != null && !defaultUrl.isBlank(),
                defaultCapability.product(),
                defaultCapability.databaseBackupModes(),
                defaultCapability.tableBackupModes(),
                defaultCapability.toolAvailable(),
                defaultCapability.restoreSupported(),
                defaultCapability.note(),
                "宿主应用当前主库"));
        try {
            ReturnResult<List<DataSourceVO>> listResult = datasourceService.list();
            List<DataSourceVO> items = listResult == null ? null : listResult.getData();
            if (items == null) {
                return result;
            }
            for (DataSourceVO vo : items) {
                if (vo == null || vo.id() == null || !"jdbc".equalsIgnoreCase(vo.type())) {
                    continue;
                }
                if (vo.status() != null && vo.status() == 0) {
                    continue;
                }
                String url = null;
                String dbName = vo.database();
                boolean available = false;
                try {
                    DatasourceJdbcInfo info = datasourceService.jdbcInfo(vo.id());
                    if (info != null && info.url() != null && !info.url().isBlank()) {
                        url = info.url();
                        String parsedDb = extractDbName(url);
                        if (parsedDb != null && !parsedDb.isBlank()) {
                            dbName = parsedDb;
                        }
                        available = true;
                    }
                } catch (Exception e) {
                    log.debug("[database-backup] 解析数据源 {} JDBC 信息失败: {}", vo.id(), e.getMessage());
                }
                BackupCapability capability = BackupCapability.inspect(url, toolConfig(url));
                result.add(new BackupTarget(
                        String.valueOf(vo.id()),
                        vo.id(),
                        vo.name() != null && !vo.name().isBlank() ? vo.name() : ("数据源 #" + vo.id()),
                        vo.type(),
                        dbName,
                        maskJdbcUrl(url),
                        false,
                        available,
                        capability.product(),
                        capability.databaseBackupModes(),
                        capability.tableBackupModes(),
                        capability.toolAvailable(),
                        capability.restoreSupported(),
                        capability.note(),
                        vo.remark()));
            }
        } catch (Exception e) {
            log.warn("[database-backup] 获取数据源中心列表失败: {}", e.getMessage());
        }
        return result;
    }

    /**
     * 备份配置视图（连接密码不外泄，jdbcUrl 中的密码段脱敏）。
     *
     * @return 配置字段表
     */
    public Map<String, Object> config() {
        return config(null);
    }

    /**
     * 指定目标数据源的备份配置视图（datasourceId 为空时回落宿主默认库）。
     *
     * @param datasourceId 数据源中心 ID（可选）
     * @return 配置字段表
     */
    public Map<String, Object> config(Long datasourceId) {
        String jdbcUrl;
        try {
            jdbcUrl = resolveConnection(datasourceId)[0];
        } catch (Exception e) {
            jdbcUrl = null;
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("enabled", properties.isEnabled());
        view.put("backupDir", backupDir().toString());
        view.put("defaultBackupDir", backupDirSettings.defaultDir());
        view.put("backupDirOverridden", backupDirSettings.overrideDir() != null);
        view.put("retentionDays", backupDirSettings.retentionDays());
        view.put("maxBackupCount", backupDirSettings.maxBackupCount());
        view.put("consistentSnapshot", properties.isConsistentSnapshot());
        view.put("writeManifest", properties.isWriteManifest());
        view.put("datasourceId", isExternalDatasource(datasourceId) ? datasourceId : null);
        view.put("targetName", resolveTargetName(datasourceId));
        view.put("jdbcUrl", maskJdbcUrl(jdbcUrl));
        view.put("dbName", extractDbName(jdbcUrl));
        view.put("running", running.get());
        return view;
    }

    /**
     * 查询备份历史（按落库时间倒序）。
     *
     * @param limit 最多返回条数（1~500）
     * @return 历史记录列表
     */
    public List<MsBackupHistory> history(int limit) {
        return history(limit, null, null);
    }

    /**
     * 查询备份历史（按落库时间倒序，支持按数据源 ID 或库名过滤）。
     *
     * @param limit        最多返回条数（1~500）
     * @param datasourceId 数据源中心 ID（可选，非空时按该数据源库名过滤）
     * @param dbName       数据库名（可选，优先于 datasourceId）
     * @return 历史记录列表
     */
    public List<MsBackupHistory> history(int limit, Long datasourceId, String dbName) {
        return historyPage(limit, 0, datasourceId, dbName, null).records();
    }

    /**
     * 分页查询备份历史（服务端分页 + 关键字检索）。
     *
     * <p>历史表随每次备份增长（194 实测已 756 个批次目录），前端硬编码 {@code limit=50}
     * 会让第 51 条之后的记录既看不到也删不掉；本方法提供 offset 与关键字，前端据此做
     * 真分页，避免「搜索结果为空」被误读成「确实没有」。</p>
     *
     * @param pageSize     每页条数（1~500）
     * @param offset       跳过条数（≥0）
     * @param datasourceId 数据源中心 ID（可选，非空时按该数据源库名过滤）
     * @param dbName       数据库名（可选，优先于 datasourceId）
     * @param keyword      关键字（可选；匹配库名 / 备份目录 / 错误信息）
     * @return 当前页记录与过滤后的总数
     */
    public BackupHistoryPage historyPage(int pageSize, int offset, Long datasourceId,
                                         String dbName, String keyword) {
        return historyPage(pageSize, offset, datasourceId, dbName, keyword, null, null, null, null);
    }

    /**
     * 分页查询备份历史（带状态/范围/导出内容过滤与排序）。
     *
     * <p>状态与排序此前只在前端当前页内生效，翻页后会「看起来像没过滤」；本次把它们下沉到
     * 服务端，和关键字一样参与总数计算。{@code status} 只认 success/failure，
     * {@code scope} 只认 database/table，{@code includeData} 只认 true/false，其余值视为不限，
     * 避免旧前端传来的空串把查询误收窄成 0 条。</p>
     *
     * @param pageSize     每页条数（1~500）
     * @param offset       跳过条数（≥0）
     * @param datasourceId 数据源中心 ID（可选）
     * @param dbName       数据库名（可选，优先于 datasourceId）
     * @param keyword      可选关键字
     * @param status       success / failure（可选）
     * @param scope        database / table（可选）
     * @param includeData  true=含数据 / false=仅结构（可选）
     * @param order        timeDesc（默认）/ timeAsc / costDesc
     * @return 当前页记录与过滤后的总数
     */
    public BackupHistoryPage historyPage(int pageSize, int offset, Long datasourceId,
                                         String dbName, String keyword,
                                         String status, String scope, Boolean includeData, String order) {
        int capped = Math.min(Math.max(pageSize, 1), 500);
        int skip = Math.max(offset, 0);
        String filterDb = (dbName != null && !dbName.isBlank()) ? dbName.trim() : null;
        if (filterDb == null && isExternalDatasource(datasourceId)) {
            try {
                filterDb = extractDbName(resolveConnection(datasourceId)[0]);
            } catch (Exception e) {
                throw new IllegalArgumentException("无法解析目标数据源的历史范围", e);
            }
            if (filterDb == null || filterDb.isBlank()) {
                throw new IllegalArgumentException("目标数据源没有可用于过滤历史的库名");
            }
        }
        String kw = (keyword != null && !keyword.isBlank()) ? keyword.trim() : null;
        var countQuery = Wrappers.<MsBackupHistory>lambdaQuery();
        var pageQuery = Wrappers.<MsBackupHistory>lambdaQuery();
        if (filterDb != null && !filterDb.isBlank()) {
            countQuery.eq(MsBackupHistory::getDbName, filterDb);
            pageQuery.eq(MsBackupHistory::getDbName, filterDb);
        }
        if (kw != null) {
            countQuery.and(w -> w.like(MsBackupHistory::getDbName, kw)
                    .or().like(MsBackupHistory::getBackupPath, kw)
                    .or().like(MsBackupHistory::getErrorMessage, kw));
            pageQuery.and(w -> w.like(MsBackupHistory::getDbName, kw)
                    .or().like(MsBackupHistory::getBackupPath, kw)
                    .or().like(MsBackupHistory::getErrorMessage, kw));
        }
        // 状态过滤：只认 success/failure；其余（含空串）视为不过滤，避免旧请求把结果收窄成空。
        String st = status == null ? "" : status.trim().toLowerCase(Locale.ROOT);
        if ("success".equals(st)) {
            countQuery.eq(MsBackupHistory::getSuccess, 1);
            pageQuery.eq(MsBackupHistory::getSuccess, 1);
        } else if ("failure".equals(st)) {
            countQuery.eq(MsBackupHistory::getSuccess, 0);
            pageQuery.eq(MsBackupHistory::getSuccess, 0);
        }
        // 范围过滤：database / table（历史里还有空值旧行，只在显式传参时才收窄）。
        String sc = scope == null ? "" : scope.trim().toLowerCase(Locale.ROOT);
        if ("database".equals(sc) || "table".equals(sc)) {
            countQuery.eq(MsBackupHistory::getBackupScope, sc);
            pageQuery.eq(MsBackupHistory::getBackupScope, sc);
        }
        // 导出内容过滤：true=含数据(1) / false=仅结构(0)。
        if (includeData != null) {
            int flag = includeData ? 1 : 0;
            countQuery.eq(MsBackupHistory::getIncludeData, flag);
            pageQuery.eq(MsBackupHistory::getIncludeData, flag);
        }
        long total = backupHistoryMapper.selectCount(countQuery);
        String ord = order == null ? "" : order.trim().toLowerCase(Locale.ROOT);
        var ordered = pageQuery;
        if ("timeasc".equals(ord)) {
            ordered = ordered.orderByAsc(MsBackupHistory::getCreateTime).orderByAsc(MsBackupHistory::getId);
        } else if ("costdesc".equals(ord)) {
            ordered = ordered.orderByDesc(MsBackupHistory::getDurationMillis).orderByDesc(MsBackupHistory::getId);
        } else {
            ordered = ordered.orderByDesc(MsBackupHistory::getCreateTime).orderByDesc(MsBackupHistory::getId);
        }
        List<MsBackupHistory> rows = backupHistoryMapper.selectList(ordered
                .last("LIMIT " + capped + " OFFSET " + skip));
        fillAvailability(rows);
        return new BackupHistoryPage(rows, total);
    }

    /**
     * 备份历史统计（同范围：按数据源/库名过滤，不带关键字与筛选）。
     *
     * <p>统计带只回答「这个目标最近备份得怎么样」：总数、成功、失败、成功率、总大小、
     * 最近一次失败时间与原因。口径与 {@link #historyPage} 的范围解析共用
     * （{@code dbName} 优先于 {@code datasourceId}，外部数据源仍按解析出的库名收窄）。</p>
     *
     * @param datasourceId 数据源中心 ID（可选）
     * @param dbName       数据库名（可选）
     * @return 统计视图（字段为 null 表示尚无样本，前端显示「暂无数据」而不是 0）
     */
    public BackupHistoryStats historyStats(Long datasourceId, String dbName) {
        String filterDb = (dbName != null && !dbName.isBlank()) ? dbName.trim() : null;
        if (filterDb == null && isExternalDatasource(datasourceId)) {
            try {
                filterDb = extractDbName(resolveConnection(datasourceId)[0]);
            } catch (Exception e) {
                throw new IllegalArgumentException("无法解析目标数据源的历史范围", e);
            }
            if (filterDb == null || filterDb.isBlank()) {
                throw new IllegalArgumentException("目标数据源没有可用于过滤历史的库名");
            }
        }
        var query = Wrappers.<MsBackupHistory>lambdaQuery();
        if (filterDb != null && !filterDb.isBlank()) {
            query.eq(MsBackupHistory::getDbName, filterDb);
        }
        List<MsBackupHistory> rows = backupHistoryMapper.selectList(query
                .orderByDesc(MsBackupHistory::getCreateTime)
                .orderByDesc(MsBackupHistory::getId));
        long total = rows.size();
        long success = rows.stream().filter(r -> Integer.valueOf(1).equals(r.getSuccess())).count();
        long failure = total - success;
        long totalBytes = rows.stream().mapToLong(r -> r.getTotalSizeBytes() == null ? 0L : r.getTotalSizeBytes()).sum();
        MsBackupHistory lastFailure = rows.stream()
                .filter(r -> !Integer.valueOf(1).equals(r.getSuccess()))
                .findFirst().orElse(null);
        Double successRate = total == 0 ? null : (double) success / (double) total;
        // 下钻口径（与总数同范围）：近 7 日只看落库时间窗（createTime >= now-7d），口径与统计带其余项一致
        java.time.LocalDateTime weekAgo = java.time.LocalDateTime.now().minusDays(7);
        long weekTotal = rows.stream().filter(r -> r.getCreateTime() != null && !r.getCreateTime().isBefore(weekAgo)).count();
        long weekSuccess = rows.stream()
                .filter(r -> r.getCreateTime() != null && !r.getCreateTime().isBefore(weekAgo))
                .filter(r -> Integer.valueOf(1).equals(r.getSuccess())).count();
        Double weekSuccessRate = weekTotal == 0 ? null : (double) weekSuccess / (double) weekTotal;
        // 失败 Top 数据源（按库名聚合取前 3）：统计带点选后直接灌进历史筛选，不另起前端聚合
        java.util.Map<String, Long> failByDb = new java.util.LinkedHashMap<>();
        rows.stream().filter(r -> !Integer.valueOf(1).equals(r.getSuccess()))
                .forEach(r -> failByDb.merge(r.getDbName() == null ? "未知库" : r.getDbName(), 1L, Long::sum));
        java.util.List<BackupHistoryStats.FailureTop> failureTop = failByDb.entrySet().stream()
                .sorted(java.util.Map.Entry.<String, Long>comparingByValue(java.util.Comparator.reverseOrder()))
                .limit(3)
                .map(e -> new BackupHistoryStats.FailureTop(e.getKey(), e.getValue()))
                .toList();
        // 平均耗时只统计有耗时样本的行，无样本时为 null（前端显示占位，不冒充 0ms）
        java.util.OptionalDouble avg = rows.stream()
                .filter(r -> r.getDurationMillis() != null && r.getDurationMillis() > 0)
                .mapToLong(MsBackupHistory::getDurationMillis)
                .average();
        Double avgDurationMs = avg.isPresent() ? avg.getAsDouble() : null;
        return new BackupHistoryStats(total, success, failure, successRate, totalBytes,
                lastFailure == null ? null : lastFailure.getCreateTime(),
                lastFailure == null ? null : lastFailure.getErrorMessage(),
                weekTotal, weekSuccess, weekSuccessRate, failureTop, avgDurationMs);
    }

    /**
     * 备份历史统计视图。
     *
     * @param total          总条数
     * @param success        成功条数
     * @param failure        失败条数
     * @param successRate    成功率（0~1，无样本时为 null）
     * @param totalBytes     产物总字节数
     * @param lastFailureAt  最近一次失败的落库时间（无失败时为 null）
     * @param lastFailureMsg 最近一次失败的原因（无失败时为 null）
     * @param weekTotal      近 7 日总条数
     * @param weekSuccess    近 7 日成功条数
     * @param weekSuccessRate 近 7 日成功率（无样本时为 null）
     * @param failureTop     失败最多的前 3 个库（按失败数倒序）
     * @param avgDurationMs  平均耗时毫秒（无样本时为 null）
     */
    public record BackupHistoryStats(long total, long success, long failure, Double successRate,
                                     long totalBytes, LocalDateTime lastFailureAt, String lastFailureMsg,
                                     long weekTotal, long weekSuccess, Double weekSuccessRate,
                                     java.util.List<FailureTop> failureTop, Double avgDurationMs) {

        /** 失败最多的库（统计带下钻用）。 */
        public record FailureTop(String dbName, long failure) {
        }
    }

    /**
     * 备份历史分页结果。
     *
     * @param records 当前页记录（已回填 available）
     * @param total   过滤后的总条数
     */
    public record BackupHistoryPage(List<MsBackupHistory> records, long total) {
    }

    /**
     * 为历史记录回填 available（按磁盘实况判定产物是否仍可恢复）。
     *
     * @param rows 历史记录（原地修改）
     */
    private void fillAvailability(List<MsBackupHistory> rows) {
        for (MsBackupHistory row : rows) {
            if (row.getBackupPath() == null) {
                row.setAvailable(false);
                continue;
            }
            try {
                Path original = resolveBackupPath(row.getBackupPath(), false);
                if (!Files.exists(original, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    Path archive = resolveBackupPath(
                            Paths.get("archive").resolve(original.getFileName() + ".zip").toString(), false);
                    if (Files.isRegularFile(archive, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                        row.setBackupPath(archive.toAbsolutePath().normalize().toString());
                        row.setManifestPath(null);
                        row.setAvailable(true);
                    } else {
                        // 目录已被保留策略清理且无归档：保留原始路径供排查，但标记不可恢复，
                        // 避免前端据此拼出 database.sql 后让用户反复点「预检/恢复」才报错。
                        row.setAvailable(false);
                    }
                } else {
                    row.setBackupPath(original.toString());
                    // 历史表的 manifest_path 可能是空串而不是 NULL（旧记录/手工导入）：
                    // 空串交给 resolveBackupPath 会抛「备份路径不能为空」，外层 catch
                    // 随即把整行置为不可恢复并清掉 backup_path——明明目录和 database.sql
                    // 都在，前端却看不到路径。空串按「没有清单」处理。
                    if (row.getManifestPath() != null && !row.getManifestPath().isBlank()) {
                        Path manifest = resolveBackupPath(row.getManifestPath(), false);
                        row.setManifestPath(Files.isRegularFile(manifest,
                                java.nio.file.LinkOption.NOFOLLOW_LINKS) ? manifest.toString() : null);
                    } else {
                        row.setManifestPath(null);
                    }
                    // 目录在：新批次要求 database.sql 存在，单文件批次本身即为可恢复脚本
                    row.setAvailable(isRestorableArtifact(original));
                }
            } catch (RuntimeException e) {
                // 历史表可能保留旧路径；越界或链接重定向的路径不能回传给前端。
                row.setBackupPath(null);
                row.setManifestPath(null);
                row.setAvailable(false);
            }
        }
    }

    /**
     * 判断备份路径是否真的可以拿来恢复。
     *
     * <p>目录形态要求 {@code database.sql} 存在（新批次固定文件名）；单文件形态
     * （{@code .sql}/{@code .zip}）本身即产物，存在即可恢复。</p>
     *
     * @param path 备份路径（后端已做过越界校验）
     * @return 可恢复返回 true
     */
    private boolean isRestorableArtifact(Path path) {
        if (Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            String name = path.getFileName().toString().toLowerCase();
            return name.endsWith(".sql") || name.endsWith(".zip");
        }
        return Files.isRegularFile(path.resolve("database.sql"), java.nio.file.LinkOption.NOFOLLOW_LINKS);
    }

    // ==================== 备份 ====================

    /**
     * 一次备份请求：目标数据源 + 备份范围 + 选中的表 + 是否导出数据 + 备份模式。
     *
     * <p>`scope=database` 备份整库（tables 非空时只备份这些表）；`scope=table` 走表级
     * 备份 SPI（tables 必须非空）。`mode=auto` 原生优先、失败/缺工具回落 JDBC；
     * `native` 强制原生（仍允许失败兜底）；`jdbc` 强制 JDBC。</p>
     *
     * @param datasourceId 数据源中心 ID（为空或 &le;0 时备份宿主默认库）
     * @param tables       选中的表；database 范围为空表示全部
     * @param includeData  是否导出数据行（false = 仅表结构）
     * @param scope        备份范围：database / table
     * @param mode         备份模式：auto / native / jdbc
     */
    public record BackupRequest(Long datasourceId, List<String> tables, Boolean includeData,
                                String scope, String mode) {
        public BackupRequest {
            tables = tables == null ? List.of() : tables.stream()
                    .filter(table -> table != null && !table.isBlank())
                    .map(String::trim)
                    .distinct()
                    .toList();
            // 未显式传 includeData 时按「结构 + 数据」处理，避免省略字段被当成仅结构
            includeData = includeData == null || includeData;
            scope = scope == null || scope.isBlank() ? "database" : scope.trim().toLowerCase();
            if (!"table".equals(scope)) {
                scope = "database";
            }
            mode = mode == null || mode.isBlank() ? "auto" : mode.trim().toLowerCase();
            if (!"native".equals(mode) && !"jdbc".equals(mode)) {
                mode = "auto";
            }
        }

        /**
         * 兼容旧调用：默认整库、自动模式。
         *
         * @param datasourceId 数据源 ID
         * @param tables       选表
         * @param includeData  是否导出数据
         */
        public BackupRequest(Long datasourceId, List<String> tables, Boolean includeData) {
            this(datasourceId, tables, includeData, "database", "auto");
        }
    }

    /**
     * 触发一次数据库备份（异步执行，进度经 SSE 推送）。
     *
     * <p>同一时间只允许一个备份/恢复任务；重复触发抛 {@link IllegalStateException}。</p>
     */
    public void triggerBackup() {
        triggerBackup(new BackupRequest(null, List.of(), true));
    }

    /**
     * 触发一次指定目标数据源的整库备份（异步执行，进度经 SSE 推送）。
     *
     * <p>同一时间只允许一个备份/恢复任务；重复触发抛 {@link IllegalStateException}。</p>
     *
     * @param datasourceId 数据源中心 ID（为空或 &le;0 时备份宿主默认库）
     */
    public void triggerBackup(Long datasourceId) {
        triggerBackup(new BackupRequest(datasourceId, List.of(), true));
    }

    /**
     * 触发一次带范围的数据库备份（异步执行，进度经 SSE 推送）。
     *
     * @param request 目标数据源、选表与数据开关
     */
    public void triggerBackup(BackupRequest request) {
        checkEnabled();
        BackupOperLogRecorder.OperLogContext logContext = operLogRecorder.capture();
        if (!running.compareAndSet(false, true)) {
            recordBackupLog(request, logContext, null, "已有备份/恢复任务在执行中，请等待完成后再试", 0L);
            throw new IllegalStateException("已有备份/恢复任务在执行中，请等待完成后再试");
        }
        try {
            publishSubmitted(TYPE_BACKUP, request.datasourceId());
            executor.submit(() -> doBackup(request, logContext));
        } catch (Exception e) {
            running.set(false);
            recordBackupLog(request, logContext, null, e.getMessage(), 0L);
            throw e;
        }
    }

    /**
     * 读取目标库的表清单（与备份同一套 include/exclude 规则）。
     *
     * @param request 备份请求
     * @return 表名列表
     */
    public List<String> listTables(BackupRequest request) {
        return backupManager.listTables(buildBackupConfig(request));
    }

    /**
     * 同步执行一次备份（供队列 worker 使用）。
     *
     * <p>与异步入口共用同一把单任务锁：手动备份/恢复在跑时抛
     * {@link IllegalStateException}，队列据此把任务放回 PENDING 稍后重试，
     * 不会并发执行第二个备份。</p>
     *
     * @param request      备份请求
     * @param historyStore 历史存储；队列的按表子任务传 no-op，由任务表记账
     * @return 备份结果
     */
    public BackupResult runBackupNow(BackupRequest request, BackupHistoryStore historyStore) {
        checkEnabled();
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("已有备份/恢复任务在执行中，请等待完成后再试");
        }
        try {
            publishSubmitted(TYPE_BACKUP, request.datasourceId());
            BackupResult result = executeBackup(request, historyStore);
            if (result != null && !result.isSuccess()
                    && !BackupEvent.PHASE_FAILURE.equals(currentStatus.get("phase"))) {
                publishFailure(TYPE_BACKUP, result.getErrorMessage());
            }
            return result == null ? BackupResult.failure("备份未返回结果") : result;
        } catch (Exception e) {
            log.error("[database-backup] 同步备份任务异常", e);
            publishFailure(TYPE_BACKUP, e.getMessage());
            return BackupResult.failure(e.getMessage());
        } finally {
            finishTask();
        }
    }

    /**
     * 备份任务体：构建配置 → 交给 utils 门面执行；进度与终态由监听器广播。
     *
     * @param request 备份请求（目标、选表、数据开关）
     */
    private void doBackup(BackupRequest request, BackupOperLogRecorder.OperLogContext logContext) {
        long startedAt = System.currentTimeMillis();
        BackupResult result = null;
        String failure = null;
        try {
            result = executeBackup(request, null, logContext == null ? null : logContext.operator());
            if (result != null && !result.isSuccess()
                    && !BackupEvent.PHASE_FAILURE.equals(currentStatus.get("phase"))) {
                publishFailure(TYPE_BACKUP, result.getErrorMessage());
            }
        } catch (Exception e) {
            log.error("[database-backup] 备份任务异常", e);
            publishFailure(TYPE_BACKUP, e.getMessage());
            failure = e.getMessage();
        } finally {
            finishTask();
            // 成功后自动校验回写（最佳努力，不改备份终态；失败备份不跑校验）
            if (result != null && result.isSuccess() && result.getBackupPath() != null) {
                autoVerifyAndRecord(result.getBackupPath().toString(), logContext);
            }
            recordBackupLog(request, logContext, result, failure, System.currentTimeMillis() - startedAt);
        }
    }

    /**
     * 按数据库族取工具配置（bin 目录来自 plugin.monitor.database-backup.tool-dirs）。
     *
     * @param jdbcUrl JDBC 连接串
     * @return 工具配置（binDir 可为空，表示走 PATH）
     */
    private DatabaseToolConfig toolConfig(String jdbcUrl) {
        String product = DatabaseProducts.detect(jdbcUrl);
        String binDir = properties.getToolDirs() == null ? null : properties.getToolDirs().get(product);
        return DatabaseToolConfig.builder().binDir(binDir).build();
    }

    /**
     * 按请求范围执行数据库级或表级备份。
     *
     * @param request      备份请求
     * @param historyStore 历史存储（队列按表子任务传 no-op）
     * @return 备份结果
     */
    private BackupResult executeBackup(BackupRequest request, BackupHistoryStore historyStore) {
        return executeBackup(request, historyStore, null);
    }

    /**
     * 按请求范围执行备份，并把触发人写进历史元数据。
     *
     * <p>操作人必须在触发线程捕获（后台线程没有请求上下文）：直接备份由
     * {@code triggerBackup} 传入已捕获的上下文，队列按表子任务用 no-op 存储落不了历史，
     * 这里的操作人只对真实落库的那条记录生效。</p>
     *
     * @param request      备份请求
     * @param historyStore 历史存储（队列按表子任务传 no-op）
     * @param operator     触发人（可为 null）
     * @return 备份结果
     */
    private BackupResult executeBackup(BackupRequest request, BackupHistoryStore historyStore, String operator) {
        DbBackupHistoryStore.useMeta(new DbBackupHistoryStore.HistoryMeta(
                request.datasourceId(),
                request.scope(),
                request.tables().isEmpty() ? null : Json.toJson(request.tables()),
                request.mode(),
                Boolean.FALSE.equals(request.includeData()) ? 0 : 1,
                operator));
        try {
            if ("table".equals(request.scope())) {
                if (request.tables().isEmpty()) {
                    return BackupResult.failure("表备份必须指定表清单");
                }
                return backupManager.backupTables(TableBackupConfig.builder()
                        .database(buildBackupConfig(request, historyStore))
                        .tables(new LinkedHashSet<>(request.tables()))
                        .build());
            }
            return backupManager.backupDatabase(buildBackupConfig(request, historyStore));
        } finally {
            // 审计记录已在 manager 返回前落库；这里只清理线程上下文，避免串到下一个任务
            DbBackupHistoryStore.clearMeta();
        }
    }

    /**
     * 构建数据库备份配置：连接信息 + 表范围/数据开关 + 备份目录/保留策略 + 历史落库 + SSE 监听器。
     *
     * @param request 备份请求
     * @return 备份配置
     */
    private DatabaseBackupConfig buildBackupConfig(BackupRequest request) {
        return buildBackupConfig(request, null);
    }

    /**
     * 构建数据库备份配置；historyStore 为空时用宿主默认历史存储。
     *
     * @param request      备份请求
     * @param historyStore 历史存储（队列按表子任务传 no-op）
     * @return 备份配置
     */
    private DatabaseBackupConfig buildBackupConfig(BackupRequest request, BackupHistoryStore historyStore) {
        String[] conn = resolveConnection(request.datasourceId());
        DatabaseToolConfig toolConfig = toolConfig(conn[0]);
        return DatabaseBackupConfig.builder()
                .jdbcUrl(conn[0])
                .username(conn[1])
                .password(conn[2])
                .includeTables(new LinkedHashSet<>(request.tables()))
                .includeData(request.includeData())
                .backupMode(request.mode())
                .toolConfig(toolConfig)
                .backupDir(backupDir())
                .retentionDays(backupDirSettings.retentionDays())
                .maxBackupCount(backupDirSettings.maxBackupCount())
                .consistentSnapshot(properties.isConsistentSnapshot())
                .writeManifest(properties.isWriteManifest())
                .historyStore(historyStore == null ? dbBackupHistoryStore : historyStore)
                .listeners(List.of(backupListener()))
                .build();
    }

    /**
     * 备份事件监听器：把 utils 回调转成 SSE 广播与状态快照更新。
     *
     * @return 备份监听器
     */
    private BackupListener backupListener() {
        return new BackupListener() {
            @Override
            public void onStart(BackupEvent event) {
                publishBackupEvent(event);
            }

            @Override
            public void onTableDone(BackupEvent event) {
                publishBackupEvent(event);
            }

            @Override
            public void onSuccess(BackupEvent event) {
                publishBackupEvent(event);
            }

            @Override
            public void onFailure(BackupEvent event) {
                publishBackupEvent(event);
            }
        };
    }

    /**
     * 备份事件 → SSE 载荷（Path 等对象转字符串，避免序列化噪音）。
     *
     * @param event utils 备份事件
     */
    private void publishBackupEvent(BackupEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", TYPE_BACKUP);
        payload.put("phase", event.getPhase());
        payload.put("time", str(event.getTime()));
        payload.put("dbName", event.getDbName());
        payload.put("table", event.getTable());
        payload.put("tableRows", event.getTableRows());
        payload.put("totalRows", event.getTotalRows());
        payload.put("totalTables", event.getTotalTables());
        payload.put("finishedTables", event.getFinishedTables());
        payload.put("errorMessage", event.getErrorMessage());
        BackupResult result = event.getResult();
        if (result != null) {
            payload.put("success", result.isSuccess());
            payload.put("backupPath", str(result.getBackupPath()));
            payload.put("fileCount", result.getFileCount());
            payload.put("totalSize", result.getTotalSize());
            payload.put("durationMillis", result.getDurationMillis());
            if (result.getErrorMessage() != null) {
                payload.put("errorMessage", result.getErrorMessage());
            }
        }
        publish(payload);
    }

    // ==================== 恢复 ====================

    /**
     * 触发一次恢复（异步执行，进度经 SSE 推送）。
     *
     * <p>恢复会向目标库写入数据，必须显式确认（confirm=true）。</p>
     *
     * @param params 恢复参数
     */
    public void triggerRestore(RestoreParams params) {
        checkEnabled();
        if (!params.confirm()) {
            throw new IllegalArgumentException("恢复操作会写入目标库，必须显式传 confirm=true");
        }
        BackupOperLogRecorder.OperLogContext logContext = operLogRecorder.capture();
        if (!running.compareAndSet(false, true)) {
            recordRestoreLog(params, logContext, null, "已有备份/恢复任务在执行中，请等待完成后再试", 0L);
            throw new IllegalStateException("已有备份/恢复任务在执行中，请等待完成后再试");
        }
        try {
            publishSubmitted(TYPE_RESTORE, params.datasourceId());
            executor.submit(() -> doRestore(params, logContext));
        } catch (Exception e) {
            running.set(false);
            recordRestoreLog(params, logContext, null, e.getMessage(), 0L);
            throw e;
        }
    }

    /**
     * 恢复任务体。
     *
     * @param params 恢复参数
     */
    private void doRestore(RestoreParams params, BackupOperLogRecorder.OperLogContext logContext) {
        long startedAt = System.currentTimeMillis();
        DatabaseRestoreResult result = null;
        String failure = null;
        try {
            String[] conn = resolveConnection(params.datasourceId());
            if (params.createDatabaseIfNotExists()) {
                conn = ensureDatabaseExists(conn, params.newDatabaseName());
            }
            DatabaseRestoreConfig config = DatabaseRestoreConfig.builder()
                    .jdbcUrl(conn[0])
                    .username(conn[1])
                    .password(conn[2])
                    .scriptFile(resolveRestoreScript(params.scriptFile()))
                    .dropBeforeCreate(params.dropBeforeCreate())
                    .continueOnError(params.continueOnError())
                    .skipEmptyCheck(params.skipEmptyCheck())
                    .verifyChecksum(params.verifyChecksum())
                    .listeners(List.of(restoreListener()))
                    .build();
            result = backupManager.restoreDatabase(config);
            if (result != null && !result.isSuccess()
                    && !RestoreEvent.PHASE_FAILURE.equals(currentStatus.get("phase"))) {
                publishFailure(TYPE_RESTORE, result.getErrorMessage());
            }
        } catch (Exception e) {
            log.error("[database-backup] 恢复任务异常", e);
            publishFailure(TYPE_RESTORE, e.getMessage());
            failure = e.getMessage();
        } finally {
            finishTask();
            recordRestoreLog(params, logContext, result, failure, System.currentTimeMillis() - startedAt);
        }
    }

    /**
     * 恢复事件监听器：把 utils 回调转成 SSE 广播与状态快照更新。
     *
     * @return 恢复监听器
     */
    private RestoreListener restoreListener() {
        return new RestoreListener() {
            @Override
            public void onStart(RestoreEvent event) {
                publishRestoreEvent(event);
            }

            @Override
            public void onProgress(RestoreEvent event) {
                publishRestoreEvent(event);
            }

            @Override
            public void onSuccess(RestoreEvent event) {
                publishRestoreEvent(event);
            }

            @Override
            public void onFailure(RestoreEvent event) {
                publishRestoreEvent(event);
            }
        };
    }

    /**
     * 恢复事件 → SSE 载荷。
     *
     * @param event utils 恢复事件
     */
    private void publishRestoreEvent(RestoreEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", TYPE_RESTORE);
        payload.put("phase", event.getPhase());
        payload.put("time", str(event.getTime()));
        payload.put("currentFile", str(event.getCurrentFile()));
        payload.put("filesTotal", event.getFilesTotal());
        payload.put("filesDone", event.getFilesDone());
        payload.put("statementsProcessed", event.getStatementsProcessed());
        payload.put("statementsExecuted", event.getStatementsExecuted());
        payload.put("statementsSkipped", event.getStatementsSkipped());
        payload.put("dryRun", event.isDryRun());
        payload.put("message", event.getMessage());
        payload.put("errorMessage", event.getErrorMessage());
        DatabaseRestoreResult result = event.getResult();
        if (result != null) {
            payload.put("success", result.isSuccess());
            payload.put("statements", result.getStatements());
            payload.put("skippedStatements", result.getSkippedStatements());
            payload.put("droppedTables", result.getDroppedTables());
            payload.put("durationMs", result.getDurationMs());
            if (result.getErrorMessage() != null) {
                payload.put("errorMessage", result.getErrorMessage());
            }
        }
        publish(payload);
    }

    // ==================== 预检 / 校验 / 删除 ====================

    /**
     * 恢复前预检 / 试运行（只读，不对目标库写数据）。
     *
     * @param params 预检参数
     * @return 预检结果
     */
    public RestorePreflight.PreflightResult preflight(PreflightParams params) {
        checkEnabled();
        Path scriptFile = resolveRestoreScript(params.scriptFile());
        BackupOperLogRecorder.OperLogContext logContext = operLogRecorder.capture();
        if (!running.compareAndSet(false, true)) {
            recordPreflightLog(params, logContext, null, "已有备份/恢复/预检任务在执行中，请等待完成后再试", 0L);
            throw new IllegalStateException("已有备份/恢复/预检任务在执行中，请等待完成后再试");
        }
        long startedAt = System.currentTimeMillis();
        try {
            String[] conn = resolveConnection(params.datasourceId());
            DatabaseRestoreConfig config = DatabaseRestoreConfig.builder()
                    .jdbcUrl(conn[0])
                    .username(conn[1])
                    .password(conn[2])
                    .scriptFile(scriptFile)
                    .dryRun(params.dryRun())
                    .verifyChecksum(params.verifyChecksum())
                    .build();
            RestorePreflight.PreflightResult result = params.dryRun()
                    ? backupManager.dryRunRestore(config)
                    : backupManager.preflightRestore(config);
            recordPreflightLog(params, logContext, result, null, System.currentTimeMillis() - startedAt);
            return result;
        } catch (RuntimeException e) {
            recordPreflightLog(params, logContext, null, e.getMessage(), System.currentTimeMillis() - startedAt);
            throw e;
        } finally {
            running.set(false);
        }
    }

    /**
     * 离线校验备份产物完整性（按清单核对字节数与 SHA-256）。
     *
     * @param target 备份目录、.sql 脚本或 .zip 归档
     * @return 校验结果
     */
    /**
     * 备份收口自动校验并回写历史（最佳努力，不阻断备份结果）。
     *
     * <p>直接备份与队列收口共用：产物存在时跑一次 manifest 核对，把 PASS/FAIL 与时间
     * 回写到该行 {@code verify_status/verify_time}；产物缺失、无清单或校验异常都只告警，
     * 不把已成功的备份改写成失败。手动校验仍走 {@link #verify(String)} 并落操作日志，
     * 两条链互不冒充。</p>
     *
     * @param backupPath 产物目录或脚本路径（可空）
     */
    public void autoVerifyAndRecord(String backupPath) {
        autoVerifyAndRecord(backupPath, null);
    }

    /**
     * 自动校验并回写历史；校验未通过（或校验本身抛错）时补一条 {@code BACKUP_VERIFY} 操作日志作为告警痕迹。
     *
     * <p>备份成功后的自动校验是「最佳努力」，不改任务终态；但用户需要能追到「产物不对」的现场，
     * 所以只在未通过时落日志，通过时不刷屏。</p>
     *
     * @param backupPath 产物路径
     * @param context    触发人上下文（可为 null；队列收口传入入队时捕获的上下文，需由调用方自行移除）
     */
    public void autoVerifyAndRecord(String backupPath, BackupOperLogRecorder.OperLogContext context) {
        if (backupPath == null || backupPath.isBlank()) {
            return;
        }
        long startedAt = System.currentTimeMillis();
        try {
            Path path = resolveBackupPath(backupPath, false);
            if (path == null || !Files.exists(path)) {
                return;
            }
            MsBackupHistory history = historyAt(path);
            if (history == null || history.getId() == null) {
                return;
            }
            BackupVerifier.VerificationResult result = backupManager.verifyBackup(path);
            history.setVerifyStatus(result.success() ? "PASS" : "FAIL");
            history.setVerifyTime(java.time.LocalDateTime.now());
            backupHistoryMapper.updateById(history);
            if (!result.success()) {
                recordAutoVerifyAlert(context, history, path, result, null, startedAt);
            }
        } catch (Exception e) {
            log.warn("[database-backup] 自动校验回写失败（不影响备份结果）: {}", e.getMessage());
            try {
                Path path = resolveBackupPath(backupPath, false);
                MsBackupHistory history = path == null ? null : historyAt(path);
                recordAutoVerifyAlert(context, history, path, null, e.getMessage(), startedAt);
            } catch (Exception ignored) {
                // 告警留痕失败不影响备份结果
            }
        }
    }

    /**
     * 自动校验未通过时补一条操作日志（成功=0），供「操作日志」筛选与排障。
     */
    private void recordAutoVerifyAlert(BackupOperLogRecorder.OperLogContext context, MsBackupHistory history,
                                      Path path, BackupVerifier.VerificationResult result, String failure,
                                      long startedAt) {
        try {
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    history == null ? null : history.getDatasourceId(),
                    "BACKUP_VERIFY",
                    "自动校验未通过",
                    path == null ? "" : absolutePosix(path),
                    verifyDetail(history, path, result, failure),
                    0,
                    System.currentTimeMillis() - startedAt));
        } catch (RuntimeException e) {
            log.warn("[database-backup] 自动校验告警留痕失败: {}", e.getMessage());
        }
    }

    public BackupVerifier.VerificationResult verify(String target) {
        long startedAt = System.currentTimeMillis();
        BackupOperLogRecorder.OperLogContext context = operLogRecorder.capture();
        Path path = resolveBackupPath(target, true);
        MsBackupHistory history = historyAt(path);
        try {
            BackupVerifier.VerificationResult result = backupManager.verifyBackup(path);
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    history == null ? null : history.getDatasourceId(),
                    "BACKUP_VERIFY",
                    "校验备份产物",
                    absolutePosix(path),
                    verifyDetail(history, path, result, null),
                    result.success() ? 1 : 0,
                    System.currentTimeMillis() - startedAt));
            return result;
        } catch (RuntimeException e) {
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    history == null ? null : history.getDatasourceId(),
                    "BACKUP_VERIFY",
                    "校验备份产物",
                    absolutePosix(path),
                    verifyDetail(history, path, null, e.getMessage()),
                    0,
                    System.currentTimeMillis() - startedAt));
            throw e;
        }
    }

    /**
     * 删除备份产物。
     *
     * @param target 相对备份根目录的路径
     * @return 删除的文件数
     */
    public int deleteBackup(String target) {
        long startedAt = System.currentTimeMillis();
        BackupOperLogRecorder.OperLogContext context = operLogRecorder.capture();
        if (!running.compareAndSet(false, true)) {
            String failure = "已有备份/恢复/预检任务在执行中，不能删除产物";
            Path path = resolveQuietly(target);
            MsBackupHistory history = path == null ? null : historyAt(path);
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    history == null ? null : history.getDatasourceId(),
                    "BACKUP_DELETE",
                    "删除备份产物",
                    path == null ? target : absolutePosix(path),
                    deleteDetail(history, path, failure, null),
                    0,
                    System.currentTimeMillis() - startedAt));
            throw new IllegalStateException(failure);
        }
        try {
            Path root = backupDir().toAbsolutePath().normalize();
            // 产物可能已被保留策略清掉（目录不存在）：此时仍要允许「删除」，
            // 否则用户无法清掉这条指向已消失目录的无效历史。
            Path path = resolveBackupPath(target, false);
            MsBackupHistory history = historyAt(path);
            int removed = deleteAllowed(path);
            cleanupEmptyDirs(root, path);
            // 无论是否删到文件都要清理失效历史：产物早已被保留策略清掉的记录，
            // 删除时 removed=0，但用户点「删除」的意图就是清掉这条无效记录。
            pruneHistoryFor(path);
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    history == null ? null : history.getDatasourceId(),
                    "BACKUP_DELETE",
                    "删除备份产物",
                    absolutePosix(path),
                    deleteDetail(history, path, null, removed),
                    1,
                    System.currentTimeMillis() - startedAt));
            return removed;
        } catch (RuntimeException e) {
            Path failedPath = resolveQuietly(target);
            MsBackupHistory failedHistory = failedPath == null ? null : historyAt(failedPath);
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    failedHistory == null ? null : failedHistory.getDatasourceId(),
                    "BACKUP_DELETE",
                    "删除备份产物",
                    failedPath == null ? target : absolutePosix(failedPath),
                    deleteDetail(failedHistory, failedPath, e.getMessage(), null),
                    0,
                    System.currentTimeMillis() - startedAt));
            throw e;
        } finally {
            running.set(false);
        }
    }

    /**
     * 按被删除的产物路径清理对应历史记录。
     *
     * <p>删除目标是备份批次目录时，历史里的 {@code backupPath} 就是该目录（或在其下），
     * 路径命中即删除该记录——不管目录还在不在：产物已被保留策略清掉的记录正是最需要
     * 清掉的一类，否则它会一直留在列表里且「预检/恢复」必然失败。删除单个文件时
     * 只有「文件路径等于 backupPath」的记录会被清，同批次其它文件的记录不受影响。</p>
     *
     * <p>删除 {@code archive/<批次>.zip} 时库里记录的仍是原始批次目录（{@code history()}
     * 只在返回视图里把 {@code backupPath} 改指归档，不回写库），所以额外用
     * 「去掉 archive 前缀与 .zip 后缀」的原始批次路径再匹配一次；否则归档删掉了、
     * 记录却留在列表里，下一次还指向已不存在的归档。</p>
     *
     * @param deleted 刚删除的路径
     */
    private void pruneHistoryFor(Path deleted) {
        try {
            String prefix = deleted.toAbsolutePath().normalize().toString();
            String originalBatch = originalBatchOfArchive(deleted);
            List<MsBackupHistory> rows = backupHistoryMapper.selectList(null);
            List<Long> stale = new ArrayList<>();
            for (MsBackupHistory row : rows) {
                String stored = row.getBackupPath();
                if (stored == null || stored.isBlank()) {
                    continue;
                }
                String normalized = stored.replace('\\', '/');
                boolean hit = matchesPath(normalized, prefix.replace('\\', '/'))
                        || (originalBatch != null && matchesPath(normalized, originalBatch.replace('\\', '/')));
                if (!hit) {
                    continue;
                }
                // 路径命中即可清理：产物已不存在时 isDirectory 为 false，但那正是最该清的记录
                // （用户点「删除」就是想移除这条指向已消失目录的无效历史）。
                stale.add(row.getId());
            }
            if (!stale.isEmpty()) {
                backupHistoryMapper.deleteByIds(stale);
                log.info("[database-backup] 删除产物后清理历史记录 {} 条: {}", stale.size(), prefix);
            }
        } catch (RuntimeException e) {
            // 历史清理失败不影响产物删除结果，但不能静默：留日志便于排查残留记录。
            log.warn("[database-backup] 清理历史记录失败: {} ({})", deleted, e.getMessage());
        }
    }

    /**
     * 批量清理「产物已不存在」的历史记录（D4 之后的日常运维入口）。
     *
     * <p>保留策略清理产物后，历史记录会越积越多且逐条「删除产物」效率极低
     * （194 实测：6 条测试记录需 12 次点击）。本方法一次性扫出所有
     * {@code available=false} 的记录并删除，返回清理条数。</p>
     *
     * <p>只删历史记录、不动磁盘（这些记录指向的产物本就已不存在）；磁盘上确实存在的
     * 产物一律保留，避免误删。</p>
     *
     * @return 清理的记录条数
     */
    public int purgeUnavailableHistory() {
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("已有备份/恢复/预检任务在执行中，不能清理历史");
        }
        try {
            List<MsBackupHistory> rows = backupHistoryMapper.selectList(null);
            fillAvailability(rows);
            List<Long> stale = rows.stream()
                    .filter(row -> Boolean.FALSE.equals(row.getAvailable()))
                    .map(MsBackupHistory::getId)
                    .toList();
            if (stale.isEmpty()) {
                return 0;
            }
            backupHistoryMapper.deleteByIds(stale);
            log.info("[database-backup] 批量清理失效历史记录 {} 条", stale.size());
            return stale.size();
        } finally {
            running.set(false);
        }
    }

    /**
     * 按「产物是什么 / 产物在哪里」定位一条备份历史行。
     *
     * <p>先取历史行里与待删路径命中的那几条，再按最近一条归属到目标数据源。命中规则与
     * {@link #pruneHistoryFor(Path)} 一致（含 archive 回退）；只有一条命中时其
     * {@code datasourceId} 才补值，否则留默认主数据源，避免同目录多个库的产物
     * （例如队列按表小批次落到同一批目录）被整批记在某一个数据源名下。</p>
     *
     * @param path 操作目标路径（脚本、目录或归档）
     * @return 命中的历史行；没有命中返回 null
     */
    private MsBackupHistory historyAt(Path path) {
        try {
            String normalized = path.toAbsolutePath().normalize().toString().replace('\\', '/');
            String originalBatch = originalBatchOfArchive(path);
            MsBackupHistory hit = null;
            int hits = 0;
            for (MsBackupHistory row : backupHistoryMapper.selectList(null)) {
                String stored = row.getBackupPath();
                if (stored == null || stored.isBlank()) {
                    continue;
                }
                String normalizedStored = stored.replace('\\', '/');
                boolean match = matchesPath(normalizedStored, normalized)
                        || matchesPath(normalized, normalizedStored)
                        || (originalBatch != null && matchesPath(normalizedStored, originalBatch.replace('\\', '/')));
                if (match) {
                    ++hits;
                    hit = row;
                }
            }
            return hits == 1 ? hit : null;
        } catch (RuntimeException e) {
            log.debug("[database-backup] 定位历史行失败: {}", e.getMessage());
            return null;
        }
    }

    private int deleteAllowed(Path path) {
        PathContainment.requireUnaliased(backupDir(), path);
        if (Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            // archive 下只有 retention 压缩出来的归档（<批次>.zip / <日期>.zip）可删，与历史列表同口径
            boolean allowed = isDeletableBackupFile(path) || (ARCHIVE_DIR.equals(archiveDirName(path)) && isArchivedBackupFile(path));
            return allowed && deleteQuietly(path) ? 1 : 0;
        }
        int removed = 0;
        for (Path child : listChildren(path)) {
            if (Files.isDirectory(child, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                removed += deleteAllowed(child);
            } else if (Files.isRegularFile(child, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                boolean allowed = isDeletableBackupFile(child)
                        || (ARCHIVE_DIR.equals(archiveDirName(child)) && isArchivedBackupFile(child));
                if (allowed) {
                    com.chua.common.support.utils.PathContainment.requireUnaliased(backupDir(), child);
                    removed += deleteQuietly(child) ? 1 : 0;
                }
            }
        }
        if (removed > 0 && listChildren(path).isEmpty()) {
            deleteQuietly(path);
        }
        return removed;
    }

    private int deleteTree(Path path) {
        int removed = 0;
        if (Files.isDirectory(path)) {
            for (Path child : listChildren(path)) {
                removed += deleteTree(child);
            }
        }
        if (deleteQuietly(path)) {
            removed++;
        }
        return removed;
    }

    private void cleanupEmptyDirs(Path root, Path from) {
        Path parent = from.getParent();
        while (parent != null && !parent.equals(root)) {
            if (!listChildren(parent).isEmpty() || !deleteQuietly(parent)) {
                break;
            }
            parent = parent.getParent();
        }
    }

    private static boolean isDeletableBackupFile(Path path) {
        String name = path.getFileName().toString();
        return ((name.startsWith("database-") || name.startsWith("database.") || name.equals("database.sql"))
                && (name.endsWith(".sql") || name.endsWith(".sqlite") || name.endsWith(".bak")))
                || (name.startsWith("database-") && name.endsWith(".zip"))
                || BackupManifest.MANIFEST_FILE_NAME.equals(name);
    }

    /**
     * 归档文件是否属于备份产物。
     *
     * <p>保留策略会把整天的批次压成 {@code archive/<yyyy-MM-dd>.zip}（见 utils
     * {@code JdbcDatabaseBackupProvider#archiveYesterday}），历史列表在批次目录消失后
     * 正是把 {@code backupPath} 指向这个归档（{@link #history} 的 archive 回退分支），
     * 所以它同样是「该条备份的产物」：只接受 zip，且文件名必须是日期或 {@code database-}
     * 批次名，避免备份根里任意 zip（其它业务产物）被当作备份删除。</p>
     *
     * @param path 归档文件
     * @return 是否允许删除
     */
    private static boolean isArchivedBackupFile(Path path) {
        String name = path.getFileName().toString();
        if (!name.endsWith(".zip")) {
            return false;
        }
        String base = name.substring(0, name.length() - ".zip".length());
        return base.startsWith("database-") || base.matches("\\d{4}-\\d{2}-\\d{2}");
    }

    /**
     * 路径命中判断：相等或以 {@code prefix/} 开头（同一批次的子产物）。
     *
     * @param normalized 已转正斜杠的候选路径
     * @param prefix     已转正斜杠的被删路径
     * @return 是否命中
     */
    private static boolean matchesPath(String normalized, String prefix) {
        return normalized.equals(prefix) || normalized.startsWith(prefix + "/");
    }

    /**
     * 若被删路径是 {@code archive/<批次>.zip}，返回原始批次目录的绝对路径。
     *
     * @param deleted 被删路径
     * @return 原始批次路径；不是归档时返回 null
     */
    private static String originalBatchOfArchive(Path deleted) {
        Path parent = deleted.getParent();
        if (parent == null || parent.getFileName() == null
                || !ARCHIVE_DIR.equals(parent.getFileName().toString())) {
            return null;
        }
        String name = deleted.getFileName().toString();
        if (!name.endsWith(".zip")) {
            return null;
        }
        return parent.resolveSibling(name.substring(0, name.length() - ".zip".length()))
                .toAbsolutePath().normalize().toString();
    }

    /**
     * 文件所在的直接父目录名（用于判定是否位于 archive 子目录）。
     *
     * @param path 文件路径
     * @return 父目录名；无父目录时为 null
     */
    private static String archiveDirName(Path path) {
        Path parent = path.getParent();
        return parent == null || parent.getFileName() == null ? null : parent.getFileName().toString();
    }

    private List<Path> listChildren(Path dir) {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.toList();
        } catch (IOException e) {
            log.warn("[database-backup] 遍历目录失败: {}", dir);
            return List.of();
        }
    }

    private boolean deleteQuietly(Path path) {
        try {
            return Files.deleteIfExists(path);
        } catch (IOException e) {
            log.warn("[database-backup] 删除失败: {} ({})", path, e.getMessage());
            return false;
        }
    }

    // ==================== 内部工具 ====================

    private void checkEnabled() {
        if (!properties.isEnabled()) {
            throw new IllegalStateException("备份中心未启用（plugin.monitor.database-backup.enabled=false）");
        }
    }

    /**
     * 统一校验备份中心的文件边界，根目录自身不作为操作目标。
     *
     * @param target 绝对路径或相对备份根目录的路径
     * @param requireExists 是否要求目标存在
     * @return 通过真实路径与词法路径校验的绝对路径
     */
    private Path resolveBackupPath(String target, boolean requireExists) {
        if (target == null || target.isBlank()) {
            throw new IllegalArgumentException("备份路径不能为空");
        }
        Path root = backupDir().toAbsolutePath().normalize();
        Path requested = Paths.get(target);
        Path candidate = requested;
        if (!requested.isAbsolute()) {
            Path workingDirectoryPath = requested.toAbsolutePath().normalize();
            candidate = workingDirectoryPath.startsWith(root) ? workingDirectoryPath : root.resolve(requested);
        }
        Path path;
        try {
            path = PathContainment.requireUnaliased(root, candidate);
        } catch (SecurityException e) {
            throw new IllegalArgumentException("备份路径必须位于备份目录内: " + target, e);
        }
        if (path.equals(root)) {
            throw new IllegalArgumentException("备份路径不能指向备份根目录: " + target);
        }
        if (requireExists && !Files.exists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("备份不存在: " + target);
        }
        return path;
    }

    /**
     * 只读预览恢复脚本前若干条语句（不执行、不落操作日志）。
     *
     * <p>仅支持已解压的 .sql 文件（zip 归档先走预检看清单）；每条只回首行与长度，
     * 避免把整脚本（含数据）灌回页面。解析按分号粗切，与恢复引擎的执行口径不完全一致，
     * 这里只作「看看前几条在写什么」的提示，不作执行依据。</p>
     *
     * @param target 脚本路径
     * @param limit  最多返回条数（1~20，默认 5）
     * @return 预览行（index / preview / length）
     */
    public java.util.List<java.util.Map<String, Object>> previewScript(String target, int limit) {
        Path path = resolveRestoreScript(target);
        String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (!name.endsWith(".sql")) {
            throw new IllegalArgumentException("语句预览仅支持 .sql 脚本，zip 归档请先做恢复预检");
        }
        int cap = Math.min(Math.max(limit, 1), 20);
        String text;
        try {
            text = Files.readString(path, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalArgumentException("读取恢复脚本失败: " + e.getMessage(), e);
        }
        java.util.List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
        for (String part : text.split(";")) {
            String stmt = part.trim();
            if (stmt.isBlank()) {
                continue;
            }
            String firstLine = stmt.lines().filter(s -> !s.isBlank()).findFirst().orElse(stmt);
            if (firstLine.length() > 240) {
                firstLine = firstLine.substring(0, 240) + "…";
            }
            java.util.Map<String, Object> row = new LinkedHashMap<>();
            row.put("index", out.size() + 1);
            row.put("preview", firstLine);
            row.put("length", stmt.length());
            out.add(row);
            if (out.size() >= cap) {
                break;
            }
        }
        return out;
    }

    /**
     * 恢复与预检共用来源校验，只接受备份根目录内的 SQL 或 ZIP 文件。
     *
     * @param target 备份来源路径
     * @return 已校验的脚本或归档路径
     */
    private Path resolveRestoreScript(String target) {
        Path path = resolveBackupPath(target, true);
        if (!Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("恢复来源必须是 SQL 脚本或 ZIP 归档文件: " + target);
        }
        String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (!name.endsWith(".sql") && !name.endsWith(".zip")) {
            throw new IllegalArgumentException("恢复来源必须是 .sql 或 .zip 文件: " + target);
        }
        return path;
    }

    private void publishSubmitted(String type, Long datasourceId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", type);
        payload.put("phase", "SUBMITTED");
        payload.put("time", LocalDateTime.now().toString());
        if (isExternalDatasource(datasourceId)) {
            payload.put("datasourceId", datasourceId);
        }
        publish(payload);
    }

    private void publishFailure(String type, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", type);
        payload.put("phase", "FAILURE");
        payload.put("time", LocalDateTime.now().toString());
        payload.put("success", false);
        payload.put("errorMessage", message);
        publish(payload);
    }

    private void publish(Map<String, Object> payload) {
        payload.put("running", running.get());
        currentStatus = Collections.unmodifiableMap(payload);
        eventStreamRegistry.broadcast(payload);
    }

    private void finishTask() {
        running.set(false);
        Map<String, Object> snapshot = new LinkedHashMap<>(currentStatus);
        snapshot.put("running", false);
        currentStatus = Collections.unmodifiableMap(snapshot);
    }

    /**
     * 备份根目录（队列合并脚本等需要落在同一白名单目录下）。
     *
     * @return 备份根目录
     */
    public Path backupRoot() {
        return backupDir();
    }

    /**
     * 目标数据库名（备份记录里的「数据库」列，队列任务收口时使用）。
     *
     * @param datasourceId 数据源中心 ID（空 = 宿主默认库）
     * @return 库名；连接信息不可解析时回落目标名称
     */
    public String dbNameOf(Long datasourceId) {
        try {
            String[] conn = resolveConnection(datasourceId);
            String dbName = extractDbName(conn[0]);
            if (dbName != null && !dbName.isBlank()) {
                return dbName;
            }
        } catch (Exception e) {
            log.debug("[database-backup] 解析库名失败: {}", e.getMessage());
        }
        return resolveTargetName(datasourceId);
    }

    /**
     * 落一条备份操作日志（异步写入数据源操作日志）。
     *
     * @param request 备份请求
     * @param context 触发时刻的调用方身份
     * @param result  备份结果（受理失败/异常时为 null）
     * @param failure 异常信息（成功为 null）
     * @param costMs  耗时（毫秒）
     */
    private void recordBackupLog(BackupRequest request, BackupOperLogRecorder.OperLogContext context,
                                 BackupResult result, String failure, long costMs) {
        try {
            String error = failure;
            if (error == null && result != null && !result.isSuccess()) {
                error = result.getErrorMessage();
            }
            if (error == null && result == null) {
                error = "备份未返回结果";
            }
            boolean tableScope = "table".equals(request.scope());
            StringBuilder detail = new StringBuilder(tableScope ? "表备份" : "整库备份");
            if (!request.tables().isEmpty()) {
                detail.append("；表 ").append(request.tables().size()).append(" 张：")
                        .append(truncate(String.join(",", request.tables()), 300));
            }
            detail.append("；导出数据：").append(Boolean.FALSE.equals(request.includeData()) ? "否" : "是");
            if (result != null && result.getBackupPath() != null) {
                detail.append("；产物：").append(result.getBackupPath());
            }
            if (result != null) {
                detail.append("；文件：").append(result.getFileCount());
            }
            if (error != null && !error.isBlank()) {
                detail.append("；错误：").append(error);
            }
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    request.datasourceId(),
                    "BACKUP",
                    tableScope ? "表备份" : "数据库备份",
                    dbNameOfSafe(request.datasourceId()),
                    detail.toString(),
                    result != null && result.isSuccess() && failure == null ? 1 : 0,
                    costMs));
        } catch (RuntimeException e) {
            log.warn("[database-backup] 记录备份操作日志失败: {}", e.getMessage());
        }
    }

    /**
     * 落一条恢复操作日志（异步写入数据源操作日志）。
     *
     * @param params  恢复参数
     * @param context 触发时刻的调用方身份
     * @param result  恢复结果（受理失败/异常时为 null）
     * @param failure 异常信息（成功为 null）
     * @param costMs  耗时（毫秒）
     */
    private void recordRestoreLog(RestoreParams params, BackupOperLogRecorder.OperLogContext context,
                                  DatabaseRestoreResult result, String failure, long costMs) {
        try {
            String error = failure;
            if (error == null && result != null && !result.isSuccess()) {
                error = result.getErrorMessage();
            }
            if (error == null && result == null) {
                error = "恢复未返回结果";
            }
            StringBuilder detail = new StringBuilder("脚本：").append(truncate(params.scriptFile(), 300));
            detail.append("；恢复前删表：").append(params.dropBeforeCreate() ? "是" : "否");
            if (result != null) {
                detail.append("；执行语句：").append(result.getStatements())
                        .append("；跳过：").append(result.getSkippedStatements());
            }
            if (error != null && !error.isBlank()) {
                detail.append("；错误：").append(error);
            }
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    params.datasourceId(),
                    "RESTORE",
                    "恢复数据库",
                    dbNameOfSafe(params.datasourceId()),
                    detail.toString(),
                    result != null && result.isSuccess() && failure == null ? 1 : 0,
                    costMs));
        } catch (RuntimeException e) {
            log.warn("[database-backup] 记录恢复操作日志失败: {}", e.getMessage());
        }
    }

    /**
     * 落一条恢复预检操作日志（异步写入数据源操作日志）。
     *
     * @param params  预检参数
     * @param context 触发时刻的调用方身份
     * @param result  预检结果（受理失败/异常时为 null）
     * @param failure 异常信息（成功为 null）
     * @param costMs  耗时（毫秒）
     */
    private void recordPreflightLog(PreflightParams params, BackupOperLogRecorder.OperLogContext context,
                                    RestorePreflight.PreflightResult result, String failure, long costMs) {
        try {
            String error = failure;
            if (error == null && result != null && !result.success()) {
                error = result.errorMessage();
            }
            StringBuilder detail = new StringBuilder("脚本：").append(truncate(params.scriptFile(), 300));
            detail.append("；模式：").append(params.dryRun() ? "试运行" : "只读预检");
            if (result != null) {
                detail.append("；检查项 ").append(result.checks().size())
                        .append("，语句 ").append(result.statementCount())
                        .append("，文件 ").append(result.filesChecked());
            }
            if (error != null && !error.isBlank()) {
                detail.append("；错误：").append(error);
            }
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    params.datasourceId(),
                    "RESTORE_PREFLIGHT",
                    "恢复预检",
                    dbNameOfSafe(params.datasourceId()),
                    detail.toString(),
                    result != null && result.success() && failure == null ? 1 : 0,
                    costMs));
        } catch (RuntimeException e) {
            log.warn("[database-backup] 记录预检操作日志失败: {}", e.getMessage());
        }
    }

    /**
     * 校验明细：归属库、路径、文件数与错误摘要。
     *
     * @param history 命中的历史行（可为 null）
     * @param path    产物路径
     * @param result  校验结果（异常时为 null）
     * @param failure 异常信息（成功为 null）
     * @return 明细文本
     */
    private String verifyDetail(MsBackupHistory history, Path path, BackupVerifier.VerificationResult result,
                                String failure) {
        StringBuilder detail = new StringBuilder("产物：").append(truncate(absolutePosix(path), 320));
        detail.append(historyLine(history));
        if (result != null) {
            detail.append("；文件 ").append(result.filesChecked())
                    .append("；错误 ").append(result.errors() == null ? 0 : result.errors().size());
        }
        detail.append(errorLine(failure));
        return detail.toString();
    }

    /**
     * 删除明细：归属库、此前产物是否可恢复、删除文件数。
     *
     * @param history 命中的历史行（可为 null）
     * @param path    待删路径（可为 null）
     * @param failure 失败原因（成功为 null）
     * @param removed 删除的文件数（失败/未执行为 null）
     * @return 明细文本
     */
    private String deleteDetail(MsBackupHistory history, Path path, String failure, Integer removed) {
        StringBuilder detail = new StringBuilder("产物：").append(truncate(path == null ? "" : absolutePosix(path), 320));
        detail.append(historyLine(history));
        if (removed != null) {
            detail.append("；删除文件 ").append(removed);
        }
        detail.append(errorLine(failure));
        return detail.toString();
    }

    /**
     * 历史归属片段。
     *
     * @param history 命中的历史行（可为 null）
     * @return 「；记录 #id（库名）」
     */
    private static String historyLine(MsBackupHistory history) {
        if (history == null) {
            return "；未匹配到历史记录";
        }
        String dbName = history.getDbName() == null || history.getDbName().isBlank() ? "" : "（" + history.getDbName() + "）";
        return "；记录 #" + history.getId() + dbName;
    }

    /**
     * 错误片段。
     *
     * @param failure 失败原因（可为 null）
     * @return 「；错误：……」（无错误时为空串）
     */
    private static String errorLine(String failure) {
        return failure == null || failure.isBlank() ? "" : "；错误：" + failure;
    }

    /**
     * 目标路径的绝对文本（正斜杠归一化，便于日志检索）。
     *
     * @param path 路径
     * @return 绝对路径文本
     */
    private static String absolutePosix(Path path) {
        return path.toAbsolutePath().normalize().toString().replace('\\', '/');
    }

    private Path resolveQuietly(String target) {
        try {
            return resolveBackupPath(target, false);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 取库名并吞掉解析异常：日志里的对象列取不到就留空，不因为换库名失败丢掉整条日志。
     *
     * @param datasourceId 数据源 ID
     * @return 库名
     */
    private String dbNameOfSafe(Long datasourceId) {
        try {
            return dbNameOf(datasourceId);
        } catch (RuntimeException e) {
            return datasourceId == null ? BackupOperLogRecorder.DEFAULT_DATASOURCE_NAME : "";
        }
    }

    /**
     * 截断长文本（日志明细有上限，表清单/脚本路径过长时保留前缀即可）。
     *
     * @param value 原值
     * @param max   最大长度
     * @return 截断后的文本
     */
    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private Path backupDir() {
        // 页面可覆盖备份根目录（BackupDirSettings）；未覆盖时回落启动参数与默认目录。
        String configured = backupDirSettings.effectiveDir();
        Path dir = Paths.get(configured).toAbsolutePath().normalize();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new IllegalStateException("备份目录不可创建: " + dir + " (" + e.getMessage() + ")");
        }
        return dir;
    }

    /**
     * 列出指定目录下的子目录（备份目录选择器用）。
     *
     * <p>只返回目录、不返回文件：选择器的语义是「选一个存放备份的目录」，
     * 把文件混进来只会让用户误选。路径为空时以当前生效的备份目录为起点。</p>
     *
     * @param path 目录绝对路径（空 = 当前备份目录）
     * @return {@code current / parent / items} 三段视图
     */
    public Map<String, Object> listDirectories(String path) {
        Path base;
        if (path == null || path.isBlank()) {
            base = backupDir();
        } else {
            Path raw = Paths.get(path.trim());
            if (!raw.isAbsolute()) {
                throw new IllegalArgumentException("目录必须是绝对路径: " + path);
            }
            base = raw.toAbsolutePath().normalize();
        }
        if (!Files.isDirectory(base)) {
            throw new IllegalArgumentException("目录不存在: " + base);
        }
        List<Map<String, Object>> items = new ArrayList<>();
        try (Stream<Path> children = Files.list(base)) {
            children.filter(Files::isDirectory)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .forEach(child -> {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("key", child.toAbsolutePath().normalize().toString());
                        item.put("name", child.getFileName().toString());
                        item.put("isDir", true);
                        items.add(item);
                    });
        } catch (IOException e) {
            throw new IllegalStateException("读取目录失败: " + base + "（" + e.getMessage() + "）");
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("current", base.toString());
        Path parent = base.getParent();
        view.put("parent", parent == null ? null : parent.toString());
        view.put("items", items);
        return view;
    }

    /**
     * 保存备份根目录（页面「配置」用）。
     *
     * @param path 目标绝对路径；空白表示清除覆盖、回落默认目录
     * @return 保存后的配置视图（与 {@link #config()} 同源）
     */
    public Map<String, Object> saveBackupDir(String path) {
        backupDirSettings.save(path);
        // 目录切换后确保新目录可创建（BackupDirSettings 已校验，这里再跑一次 backupDir() 兜住默认目录）
        backupDir();
        return config();
    }

    /**
     * 恢复到新库时确保目标库存在（仅 MySQL 族；不存在才建，存在直接返回原连接）。
     *
     * <p>库名走白名单字符校验（字母开头、字母数字下划线，长度 ≤64），杜绝把库名拼进 SQL；
     * 建库走服务器级连接（去掉库名段），账号无建库权限时明确报错，不静默回落原库。</p>
     *
     * @param conn            原连接三元组（url/username/password）
     * @param newDatabaseName 新库名（为空沿用连接串原库名）
     * @return 指向目标库的连接三元组
     */
    private String[] ensureDatabaseExists(String[] conn, String newDatabaseName) {
        String raw = newDatabaseName == null ? "" : newDatabaseName.trim();
        String current = extractDbName(conn[0]);
        String target = raw.isBlank() ? current : raw;
        if (target == null || !target.matches("[A-Za-z][A-Za-z0-9_]{0,63}")) {
            throw new IllegalArgumentException("新库名不合法（须字母开头，仅字母数字下划线，长度≤64）: " + target);
        }
        String product = "";
        try (java.sql.Connection probe = java.sql.DriverManager.getConnection(conn[0], conn[1], conn[2])) {
            product = probe.getMetaData().getDatabaseProductName();
        } catch (Exception e) {
            throw new IllegalStateException("恢复前连接目标数据源失败: " + e.getMessage(), e);
        }
        String family = product == null ? "" : product.toLowerCase(java.util.Locale.ROOT);
        if (!family.contains("mysql") && !family.contains("maria")) {
            throw new IllegalArgumentException("仅 MySQL 族支持自动建库，当前产品: " + product);
        }
        String serverUrl = stripDatabaseFromJdbcUrl(conn[0]);
        try (java.sql.Connection server = java.sql.DriverManager.getConnection(serverUrl, conn[1], conn[2]);
             java.sql.Statement st = server.createStatement();
             java.sql.ResultSet rs = st.executeQuery(
                     "SELECT SCHEMA_NAME FROM INFORMATION_SCHEMA.SCHEMATA WHERE SCHEMA_NAME = '" + target + "'")) {
            if (!rs.next()) {
                st.execute("CREATE DATABASE `" + target + "` DEFAULT CHARACTER SET utf8mb4");
                log.info("[database-backup] 已创建恢复目标库 {}", target);
            }
        } catch (Exception e) {
            throw new IllegalStateException("创建恢复目标库失败: " + e.getMessage(), e);
        }
        return new String[]{replaceDatabaseInJdbcUrl(conn[0], target), conn[1], conn[2]};
    }

    /** 去掉 JDBC URL 的库名段，得到服务器级连接串（保留参数）。 */
    private static String stripDatabaseFromJdbcUrl(String jdbcUrl) {
        String noParams = jdbcUrl.split("\\?", 2)[0];
        int slash = noParams.lastIndexOf('/');
        String base = slash >= 0 ? noParams.substring(0, slash) : noParams;
        int q = jdbcUrl.indexOf('?');
        return q >= 0 ? base + jdbcUrl.substring(q) : base;
    }

    /** 把 JDBC URL 的库名段替换为新库名（保留参数）。 */
    private static String replaceDatabaseInJdbcUrl(String jdbcUrl, String dbName) {
        String noParams = jdbcUrl.split("\\?", 2)[0];
        int slash = noParams.lastIndexOf('/');
        String base = slash >= 0 ? noParams.substring(0, slash + 1) + dbName : dbName;
        int q = jdbcUrl.indexOf('?');
        return q >= 0 ? base + jdbcUrl.substring(q) : base;
    }

    private String[] resolveConnection(Long datasourceId) {
        if (!isExternalDatasource(datasourceId)) {
            return resolveDefaultConnection();
        }
        DatasourceJdbcInfo info = datasourceService.jdbcInfo(datasourceId);
        if (info == null || info.url() == null || info.url().isBlank()) {
            throw new IllegalStateException("数据源 #" + datasourceId + " 未解析出有效的 JDBC 连接串");
        }
        return new String[]{info.url(), info.username(), info.password()};
    }

    private static boolean isExternalDatasource(Long datasourceId) {
        return datasourceId != null && datasourceId > 0;
    }

    private String resolveTargetName(Long datasourceId) {
        if (!isExternalDatasource(datasourceId)) {
            return "默认主数据源";
        }
        try {
            ReturnResult<DataSourceVO> res = datasourceService.get(datasourceId);
            if (res != null && res.getData() != null && res.getData().name() != null
                    && !res.getData().name().isBlank()) {
                return res.getData().name();
            }
        } catch (Exception ignored) {
            // 回落编号展示
        }
        return "数据源 #" + datasourceId;
    }

    private String[] resolveDefaultConnection() {
        DataSourceProperties props = dataSourcePropertiesProvider.getIfAvailable();
        if (props != null) {
            try {
                String url = props.determineUrl();
                if (url != null && !url.isBlank()) {
                    return new String[]{url, props.determineUsername(), props.determinePassword()};
                }
            } catch (Exception e) {
                log.debug("[database-backup] DataSourceProperties 解析失败，尝试数据源实例: {}", e.getMessage());
            }
        }
        HikariDataSource hikari = unwrapHikari();
        if (hikari != null && hikari.getJdbcUrl() != null && !hikari.getJdbcUrl().isBlank()) {
            return new String[]{hikari.getJdbcUrl(), hikari.getUsername(), hikari.getPassword()};
        }
        String url = environment.getProperty("spring.datasource.url");
        if (url != null && !url.isBlank()) {
            return new String[]{url,
                    environment.getProperty("spring.datasource.username"),
                    environment.getProperty("spring.datasource.password")};
        }
        throw new IllegalStateException(
                "无法解析当前数据源连接信息（DataSourceProperties / HikariDataSource / spring.datasource.url 均不可用）");
    }

    private HikariDataSource unwrapHikari() {
        DataSource dataSource = dataSourceProvider.getIfAvailable();
        if (dataSource instanceof HikariDataSource hikari) {
            return hikari;
        }
        if (dataSource != null) {
            try {
                return dataSource.unwrap(HikariDataSource.class);
            } catch (Exception ignored) {
                // 非 Hikari 连接池（Druid 等），交由后续解析路径处理
            }
        }
        return null;
    }

    private static String maskJdbcUrl(String jdbcUrl) {
        if (jdbcUrl == null) {
            return null;
        }
        return jdbcUrl.replaceAll("://([^:@/]+):[^@/]+@", "://$1:****@");
    }

    private static String extractDbName(String jdbcUrl) {
        if (jdbcUrl == null) {
            return null;
        }
        try {
            String noParams = jdbcUrl.split("\\?", 2)[0];
            int slash = noParams.lastIndexOf('/');
            return slash >= 0 ? noParams.substring(slash + 1) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static String str(Object value) {
        return value == null ? null : value.toString();
    }

    /**
     * 可备份目标数据源视图。
     *
     * @param id            目标标识（默认库为 {@code default}，外部源为数据源 ID 文本）
     * @param datasourceId  数据源中心 ID（默认库为 null）
     * @param name          展示名称
     * @param type          类型（default / jdbc）
     * @param dbName        目标库名
     * @param jdbcUrl       脱敏后的 JDBC 连接串
     * @param defaultTarget 是否为宿主默认主数据源
     * @param available     连接信息是否可解析
     * @param remark        备注
     */
    public record BackupTarget(String id,
                               Long datasourceId,
                               String name,
                               String type,
                               String dbName,
                               String jdbcUrl,
                               boolean defaultTarget,
                               boolean available,
                               String product,
                               List<String> databaseBackupModes,
                               List<String> tableBackupModes,
                               boolean toolAvailable,
                               boolean restoreSupported,
                               String capabilityNote,
                               String remark) {
    }

    /**
     * 恢复参数。
     *
     * @param scriptFile       待恢复的备份脚本/归档路径
     * @param dropBeforeCreate 恢复前对 CREATE TABLE 先执行 DROP TABLE IF EXISTS
     * @param continueOnError  单条语句失败是否继续
     * @param skipEmptyCheck   跳过「目标库非空拒绝恢复」检查
     * @param verifyChecksum   恢复前校验 manifest.json 的 SHA-256
     * @param confirm          显式确认（必须 true）
     * @param datasourceId     目标数据源 ID（可选，为空回落宿主默认库）
     * @param createDatabaseIfNotExists 目标库不存在时先建库（仅 MySQL 族；库名走安全字符校验）
     * @param newDatabaseName  新库名（仅 createDatabaseIfNotExists 时生效；为空用连接串原库名）
     */
    public record RestoreParams(String scriptFile,
                                boolean dropBeforeCreate,
                                boolean continueOnError,
                                boolean skipEmptyCheck,
                                boolean verifyChecksum,
                                boolean confirm,
                                Long datasourceId,
                                boolean createDatabaseIfNotExists,
                                String newDatabaseName) {
        public RestoreParams(String scriptFile,
                             boolean dropBeforeCreate,
                             boolean continueOnError,
                             boolean skipEmptyCheck,
                             boolean verifyChecksum,
                             boolean confirm,
                             Long datasourceId) {
            this(scriptFile, dropBeforeCreate, continueOnError, skipEmptyCheck, verifyChecksum, confirm, datasourceId, false, null);
        }

        public RestoreParams(String scriptFile,
                             boolean dropBeforeCreate,
                             boolean continueOnError,
                             boolean skipEmptyCheck,
                             boolean verifyChecksum,
                             boolean confirm) {
            this(scriptFile, dropBeforeCreate, continueOnError, skipEmptyCheck, verifyChecksum, confirm, null, false, null);
        }
    }

    /**
     * 预检参数。
     *
     * @param scriptFile     待预检的备份脚本/归档路径
     * @param dryRun         true=试运行（事务内执行后回滚）；false=只读预检
     * @param verifyChecksum 预检时是否校验 SHA-256 清单
     * @param datasourceId   目标数据源 ID（可选，为空回落宿主默认库）
     */
    public record PreflightParams(String scriptFile,
                                  boolean dryRun,
                                  boolean verifyChecksum,
                                  Long datasourceId) {
        public PreflightParams(String scriptFile,
                               boolean dryRun,
                               boolean verifyChecksum) {
            this(scriptFile, dryRun, verifyChecksum, null);
        }
    }
}
