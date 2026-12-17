package com.chua.starter.datapool.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.task.backup.BackupVerifier;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.common.support.task.backup.DatabaseToolConfig;
import com.chua.common.support.task.backup.RestorePreflight;
import com.chua.starter.datapool.support.backup.BackupDirSettings;
import com.chua.starter.datapool.support.backup.BackupEventStreamRegistry;
import com.chua.starter.datapool.support.backup.BackupPlanService;
import com.chua.starter.datapool.support.backup.BackupQueueService;
import com.chua.starter.datapool.support.backup.BackupQueueSettings;
import com.chua.starter.datapool.support.backup.DatabaseBackupService;
import com.chua.starter.datapool.support.backup.DatabaseToolService;
import com.chua.starter.datapool.support.entity.MsBackupHistory;
import com.chua.starter.datapool.support.entity.MsBackupPlan;
import com.chua.starter.datapool.support.entity.MsBackupTask;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 数据库备份中心 REST 接口。
 *
 * <p>归属 {@code spring-support-datapool-starter}，面向数据中心备份页面：
 * 查询可备份目标/配置/状态/历史、触发备份与恢复（危险操作需显式 {@code confirm=true}）、
 * 恢复前预检与试运行、离线校验备份产物、清理备份文件，以及订阅备份进度的 SSE 实时流
 * （{@code /stream}，事件帧口径见 {@link BackupEventStreamRegistry}）。</p>
 *
 * <p>同时兼容新路径 {@code /ms/datasource/database-backup} 与历史路径
 * {@code /ms/monitor/database-backup}。</p>
 *
 * @author CH
 * @since 2026/11/24
 */
@Slf4j
@Tag(name = "数据源中心", description = "数据库备份中心")
@RestController
@RequestMapping({"/ms/datasource/database-backup", "/ms/monitor/database-backup"})
@RequiredArgsConstructor
public class DatabaseBackupController {

    /**
     * 备份中心服务
     */
    private final DatabaseBackupService databaseBackupService;

    /**
     * 客户端工具配置与下载。
     */
    private final DatabaseToolService databaseToolService;

    /**
     * 备份任务队列
     */
    private final BackupQueueService backupQueueService;

    /**
     * 备份队列调度配置
     */
    private final BackupQueueSettings backupQueueSettings;

    /**
     * 备份计划（到点入队，不另起执行引擎）
     */
    private final BackupPlanService backupPlanService;

    /**
     * 备份根目录与保留策略的运行期覆盖
     */
    private final BackupDirSettings backupDirSettings;

    /**
     * 备份事件流注册中心
     */
    private final BackupEventStreamRegistry backupEventStreamRegistry;

    /**
     * 可备份目标列表（宿主默认主库 + 数据源中心已启用 JDBC 数据源）。
     *
     * @return 目标列表
     */
    @Operation(summary = "可备份目标列表")
    @GetMapping("/targets")
    public ReturnResult<List<DatabaseBackupService.BackupTarget>> targets() {
        return call("读取备份目标列表", databaseBackupService::targets);
    }

    /**
     * 备份配置（连接密码不外泄；支持按数据源 ID 切换）。
     *
     * @param datasourceId 数据源中心 ID（可选，为空回落宿主默认库）
     * @return 配置字段表
     */
    @Operation(summary = "备份配置")
    @GetMapping("/config")
    public ReturnResult<Map<String, Object>> config(
            @RequestParam(required = false) Long datasourceId) {
        return call("读取备份配置", () -> databaseBackupService.config(datasourceId));
    }

    /**
     * 当前任务状态（running/phase/进度等，含 SSE 订阅数）。
     *
     * @return 状态字段表
     */
    @Operation(summary = "当前任务状态")
    @GetMapping("/status")
    public ReturnResult<Map<String, Object>> status() {
        return call("读取任务状态", databaseBackupService::status);
    }

    /**
     * 浏览服务器目录（备份目录选择器）。
     *
     * <p>只列子目录，不列文件；路径为空时以当前生效的备份目录为起点。</p>
     *
     * @param path 目录绝对路径（可选）
     * @return {@code current / parent / items}
     */
    @Operation(summary = "浏览备份目录")
    @GetMapping("/config/dirs")
    public ReturnResult<Map<String, Object>> configDirs(
            @RequestParam(required = false) String path) {
        return call("浏览目录", () -> databaseBackupService.listDirectories(path));
    }

    /**
     * 切换备份根目录（页面「配置」）。
     *
     * <p>目录不存在会创建、不可写直接拒绝；传空串表示清除覆盖、回落启动配置的目录。</p>
     *
     * @param body {@code {"path": "绝对路径"}}
     * @return 保存后的配置视图
     */
    @Operation(summary = "保存备份根目录")
    @Permission("admin")
    @PutMapping("/config/backup-dir")
    public ReturnResult<Map<String, Object>> saveBackupDir(@RequestBody Map<String, String> body) {
        String path = body == null ? null : body.get("path");
        return call("保存备份目录", () -> databaseBackupService.saveBackupDir(path));
    }

    /**
     * 保存保留策略（保留天数 / 最大份数）；返回落盘后的生效值供页面回读渲染。
     *
     * @param body {@code {"retentionDays": 30, "maxBackupCount": 0}}
     * @return 生效视图（retentionDays / maxBackupCount）
     */
    @Operation(summary = "保存保留策略")
    @Permission("admin")
    @PutMapping("/config/retention")
    public ReturnResult<Map<String, Object>> saveRetention(@RequestBody(required = false) Map<String, Object> body) {
        Integer days = body == null ? null : intValue(body.get("retentionDays"));
        Integer max = body == null ? null : intValue(body.get("maxBackupCount"));
        int[] saved = backupDirSettings.saveRetention(days, max);
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("retentionDays", saved[0]);
        view.put("maxBackupCount", saved[1]);
        return ReturnResult.ok(view);
    }

    private static Integer intValue(Object v) {
        if (v instanceof Number n) {
            return n.intValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    /**
     * 备份历史（按落库时间倒序，支持按数据源 ID 或库名过滤）。
     *
     * @param limit        最多返回条数（1~500，默认 50）
     * @param datasourceId 数据源中心 ID（可选）
     * @param dbName       数据库名（可选，优先于 datasourceId）
     * @return 历史记录列表
     */
    @Operation(summary = "备份历史")
    @GetMapping("/history")
    public ReturnResult<List<MsBackupHistory>> history(
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(required = false) Long datasourceId,
            @RequestParam(required = false) String dbName) {
        return call("查询备份历史", () -> databaseBackupService.history(limit, datasourceId, dbName));
    }

    /**
     * 分页查询备份历史（服务端分页 + 关键字检索）。
     *
     * <p>历史表随每次备份增长，前端硬编码条数会让超出的记录不可见、不可删；
     * 本端点返回当前页与过滤后总数，供前端做真分页。</p>
     *
     * @param pageSize     每页条数（1~500，默认 20）
     * @param pageNum      页码（从 1 起，默认 1）
     * @param datasourceId 数据源中心 ID（可选）
     * @param dbName       数据库名（可选，优先于 datasourceId）
     * @param keyword      关键字（可选；匹配库名 / 备份目录 / 错误信息）
     * @param status       success / failure（可选，其余值视为不限）
     * @param scope        database / table（可选）
     * @param includeData  true=含数据 / false=仅结构（可选）
     * @param order        timeDesc（默认）/ timeAsc / costDesc
     * @return 当前页记录与总数
     */
    @Operation(summary = "分页查询备份历史")
    @GetMapping("/history/page")
    public ReturnResult<BackupHistoryPageVO> historyPage(
            @RequestParam(defaultValue = "20") int pageSize,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(required = false) Long datasourceId,
            @RequestParam(required = false) String dbName,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String scope,
            @RequestParam(required = false) Boolean includeData,
            @RequestParam(required = false) String order) {
        return call("分页查询备份历史", () -> {
            int size = Math.min(Math.max(pageSize, 1), 500);
            int offset = (Math.max(pageNum, 1) - 1) * size;
            var page = databaseBackupService.historyPage(size, offset, datasourceId, dbName, keyword, status, scope, includeData, order);
            return new BackupHistoryPageVO(page.records(), page.total(), pageNum, size);
        });
    }

    /**
     * 备份历史统计（同范围：按数据源/库名过滤）。
     *
     * @param datasourceId 数据源中心 ID（可选）
     * @param dbName       数据库名（可选，优先于 datasourceId）
     * @return 总数/成功/失败/成功率/总大小/最近失败
     */
    @Operation(summary = "备份历史统计")
    @GetMapping("/history/stats")
    public ReturnResult<DatabaseBackupService.BackupHistoryStats> historyStats(
            @RequestParam(required = false) Long datasourceId,
            @RequestParam(required = false) String dbName) {
        return call("备份历史统计", () -> databaseBackupService.historyStats(datasourceId, dbName));
    }

    /**
     * 批量清理失效历史记录（产物已被保留策略清理）。
     *
     * @return 清理的条数
     */
    @Operation(summary = "批量清理失效历史记录")
    @DeleteMapping("/history/unavailable")
    public ReturnResult<Integer> purgeUnavailableHistory() {
        return call("批量清理失效历史记录", databaseBackupService::purgeUnavailableHistory);
    }

    /**
     * 备份历史分页视图。
     *
     * @param records 当前页记录
     * @param total   过滤后总条数
     * @param pageNum 页码
     * @param pageSize 每页条数
     */
    @Schema(description = "备份历史分页结果")
    public record BackupHistoryPageVO(List<MsBackupHistory> records, long total, int pageNum, int pageSize) {
    }

    /**
     * 数据库客户端工具列表（含检测状态）。
     *
     * @return 每库工具视图
     */
    @Operation(summary = "数据库客户端工具列表")
    @GetMapping("/tools")
    public ReturnResult<List<DatabaseToolService.ToolView>> tools() {
        return call("读取工具配置", databaseToolService::list);
    }

    /**
     * 保存数据库客户端工具配置。
     *
     * @param product 数据库族
     * @param config  工具配置
     * @return 保存后的视图
     */
    @Operation(summary = "保存数据库客户端工具配置")
    @PutMapping("/tools/{product}")
    public ReturnResult<DatabaseToolService.ToolView> saveTool(@PathVariable String product,
                                                               @RequestBody DatabaseToolConfig config) {
        return call("保存工具配置", () -> databaseToolService.save(product, config));
    }

    /**
     * 检测数据库客户端工具。
     *
     * @param product 数据库族
     * @return 检测后的视图
     */
    @Operation(summary = "检测数据库客户端工具")
    @PostMapping("/tools/{product}/detect")
    public ReturnResult<DatabaseToolService.ToolView> detectTool(@PathVariable String product) {
        return call("检测工具", () -> databaseToolService.detect(product));
    }

    /**
     * 启动数据库客户端工具在线下载（仅 portable 工具）。
     *
     * @param product 数据库族
     * @param url     下载地址
     * @return 任务 ID
     */
    @Operation(summary = "下载数据库客户端工具")
    @PostMapping("/tools/{product}/download")
    public ReturnResult<String> downloadTool(@PathVariable String product, @RequestParam String url) {
        return call("下载工具", () -> databaseToolService.download(product, url));
    }

    /**
     * 查询工具下载状态。
     *
     * @param id 任务 ID
     * @return 下载状态
     */
    @Operation(summary = "数据库客户端工具下载状态")
    @GetMapping("/tools/download/{id}")
    public ReturnResult<DatabaseToolService.DownloadStatus> toolDownloadStatus(@PathVariable String id) {
        return call("读取下载状态", () -> databaseToolService.status(id));
    }

    /**
     * 触发一次数据库备份（异步执行，进度经 {@code /stream} 推送）。
     *
     * @param datasourceId 数据源中心 ID（可选，为空回落宿主默认库）
     * @return 是否受理
     */
    @Operation(summary = "触发备份")
    @Permission("admin")
    @PostMapping("/run")
    public ReturnResult<Boolean> run(@RequestParam(required = false) Long datasourceId,
                                     @RequestBody(required = false) DatabaseBackupService.BackupRequest body) {
        return call("触发备份", () -> {
            DatabaseBackupService.BackupRequest request = body == null
                    ? new DatabaseBackupService.BackupRequest(datasourceId, List.of(), true)
                    : new DatabaseBackupService.BackupRequest(
                            body.datasourceId() != null ? body.datasourceId() : datasourceId,
                            body.tables(),
                            body.includeData(),
                            body.scope(),
                            body.mode());
            databaseBackupService.triggerBackup(request);
            return true;
        });
    }

    /**
     * 备份任务队列：最近任务与表级进度。
     *
     * @param limit 最多返回条数
     * @return 任务 + 进度
     */
    @Operation(summary = "备份任务队列")
    @GetMapping("/queue")
    public ReturnResult<List<Map<String, Object>>> queue(@RequestParam(defaultValue = "20") int limit) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (MsBackupTask task : backupQueueService.list(limit)) {
            rows.add(queueRow(task));
        }
        return ReturnResult.ok(rows);
    }

    /**
     * 近期失败/取消的队列任务（供页面重试）。
     *
     * @param limit 最多返回条数
     * @return 失败/取消任务列表（含进度计数）
     */
    @Operation(summary = "可重试的备份任务")
    @GetMapping("/queue/retryable")
    public ReturnResult<List<Map<String, Object>>> retryableQueue(@RequestParam(defaultValue = "10") int limit) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (MsBackupTask task : backupQueueService.retryable(limit)) {
            rows.add(queueRow(task));
        }
        return ReturnResult.ok(rows);
    }

    /**
     * 组装队列行（任务 + 表级进度计数），两个队列端点共用同一结构。
     *
     * @param task 任务
     * @return 行数据
     */
    private Map<String, Object> queueRow(MsBackupTask task) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("task", task);
        row.putAll(backupQueueService.progress(task.getId()));
        return row;
    }

    /**
     * 队列调度配置：串行立即执行（默认）或固定间隔执行。
     *
     * @return 调度视图（mode / intervalSeconds）
     */
    @Operation(summary = "备份队列调度配置")
    @GetMapping("/queue/settings")
    public ReturnResult<BackupQueueSettings.View> queueSettings() {
        return call("读取备份队列配置", () -> backupQueueSettings.view());
    }

    /**
     * 保存队列调度配置（页面按回读结果渲染，非法值由后端归一）。
     *
     * @param body 调度配置（mode / intervalSeconds）
     * @return 落盘后的调度视图
     */
    @Operation(summary = "保存备份队列调度配置")
    @PutMapping("/queue/settings")
    public ReturnResult<BackupQueueSettings.View> saveQueueSettings(@RequestBody BackupQueueSettings.View body) {
        return call("保存备份队列配置", () -> backupQueueSettings.save(
                body == null ? null : body.mode(),
                body == null ? null : body.intervalSeconds()));
    }

    /**
     * 加入备份队列（默认串行立即执行；不占用当前手动备份）。
     *
     * @param body       备份范围
     * @param resumeMode RESUME 按表续跑 / RESTART 整任务重跑
     * @return 任务 ID
     */
    @Operation(summary = "加入备份队列")
    @Permission("admin")
    @PostMapping("/queue")
    public ReturnResult<Long> enqueue(@RequestBody DatabaseBackupService.BackupRequest body,
                                      @RequestParam(required = false, defaultValue = "RESUME") String resumeMode) {
        return call("加入备份队列", () -> backupQueueService.enqueue(body, resumeMode).getId());
    }

    /**
     * 重试失败/中断/取消的任务（按任务自身的 A/B 策略重置）。
     *
     * @param id 任务 ID
     * @return 是否受理
     */
    @Operation(summary = "重试备份任务")
    @PostMapping("/queue/{id}/retry")
    public ReturnResult<Boolean> retry(@PathVariable Long id) {
        return call("重试备份任务", () -> backupQueueService.retry(id));
    }

    /**
     * 只重试指定的失败表（其余表状态不动；点名表不存在或非失败态时明确拒绝）。
     *
     * @param id   任务 ID
     * @param body {@code {"tables": ["表名", ...]}}
     * @return 是否受理
     */
    @Operation(summary = "按表重试备份任务")
    @PostMapping("/queue/{id}/retry-tables")
    public ReturnResult<Boolean> retryTables(@PathVariable Long id,
                                             @RequestBody(required = false) java.util.Map<String, Object> body) {
        java.util.List<String> tables = new java.util.ArrayList<>();
        if (body != null && body.get("tables") instanceof java.util.List<?> list) {
            for (Object v : list) {
                if (v != null) {
                    tables.add(String.valueOf(v));
                }
            }
        }
        return call("按表重试备份任务", () -> backupQueueService.retryTables(id, tables));
    }

    /**
     * 取消尚未开始的队列任务。
     *
     * @param id 任务 ID
     * @return 是否受理
     */
    @Operation(summary = "取消备份任务")
    @PostMapping("/queue/{id}/cancel")
    public ReturnResult<Boolean> cancel(@PathVariable Long id) {
        return call("取消备份任务", () -> backupQueueService.cancel(id));
    }

    /**
     * 把队列任务下已完成的各表脚本合并成一个 SQL，供现有恢复入口使用。
     *
     * @param id 任务 ID
     * @return taskId / tables / bytes / scriptFile
     */
    @Operation(summary = "合并队列备份脚本")
    @PostMapping("/queue/{id}/merge")
    public ReturnResult<Map<String, Object>> merge(@PathVariable Long id) {
        return call("合并备份脚本", () -> backupQueueService.mergeTask(id));
    }

    /**
     * 备份计划列表（到点只往现有队列入队，不另起执行引擎）。
     *
     * @return 全部计划
     */
    @Operation(summary = "备份计划列表")
    @GetMapping("/plans")
    public ReturnResult<List<MsBackupPlan>> plans() {
        return call("读取备份计划", backupPlanService::list);
    }

    /**
     * 新增或更新备份计划（cron 非法直接拒绝，不落脏计划）。
     *
     * @param body 计划入参（name 必填；id 非空表示更新该计划）
     * @return 落库后的计划
     */
    @Operation(summary = "保存备份计划")
    @Permission("admin")
    @PostMapping("/plans")
    public ReturnResult<MsBackupPlan> savePlan(@RequestBody(required = false) java.util.Map<String, Object> body) {
        Long id = body == null ? null : longValue(body.get("id"));
        String name = body == null ? null : stringValue(body.get("name"));
        Long dsId = body == null ? null : longValue(body.get("datasourceId"));
        @SuppressWarnings("unchecked")
        java.util.List<String> tables = body == null ? List.of() : stringList(body.get("tables"));
        Boolean includeData = body == null ? null : boolValue(body.get("includeData"));
        String resumeMode = body == null ? null : stringValue(body.get("resumeMode"));
        String cron = body == null ? null : stringValue(body.get("cron"));
        Boolean enabled = body == null ? null : boolValue(body.get("enabled"));
        return call("保存备份计划", () -> backupPlanService.save(id,
                new BackupPlanService.PlanInput(name, dsId, tables, includeData, resumeMode, cron, enabled)));
    }

    /**
     * 删除备份计划（已入队任务与历史记录不受影响）。
     *
     * @param id 计划 ID
     * @return 是否受理
     */
    @Operation(summary = "删除备份计划")
    @Permission("admin")
    @DeleteMapping("/plans/{id}")
    public ReturnResult<Boolean> deletePlan(@PathVariable Long id) {
        return call("删除备份计划", () -> backupPlanService.delete(id));
    }

    /**
     * 启停备份计划；启用时按 cron 重算下次运行时间。
     *
     * @param id   计划 ID
     * @param body {@code {"enabled": true}}
     * @return 是否受理
     */
    @Operation(summary = "启停备份计划")
    @Permission("admin")
    @PutMapping("/plans/{id}/enabled")
    public ReturnResult<Boolean> setPlanEnabled(@PathVariable Long id,
                                               @RequestBody(required = false) java.util.Map<String, Object> body) {
        boolean enabled = body != null && Boolean.TRUE.equals(boolValue(body.get("enabled")));
        return call("启停备份计划", () -> backupPlanService.setEnabled(id, enabled));
    }

    /**
     * 手动触发一次计划（停用计划也可手动跑，立即往现有队列入队）。
     *
     * @param id 计划 ID
     * @return 新生成的队列任务 ID
     */
    @Operation(summary = "手动触发备份计划")
    @Permission("admin")
    @PostMapping("/plans/{id}/trigger")
    public ReturnResult<Long> triggerPlan(@PathVariable Long id) {
        return call("触发备份计划", () -> backupPlanService.triggerNow(id));
    }

    private static Long longValue(Object v) {
        if (v instanceof Number n) {
            return n.longValue();
        }
        if (v instanceof String s && !s.isBlank()) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static String stringValue(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private static Boolean boolValue(Object v) {
        if (v instanceof Boolean b) {
            return b;
        }
        if (v instanceof Number n) {
            return n.intValue() != 0;
        }
        if (v instanceof String s) {
            return Boolean.parseBoolean(s.trim());
        }
        return null;
    }

    private static java.util.List<String> stringList(Object v) {
        if (!(v instanceof java.util.List<?> list)) {
            return List.of();
        }
        java.util.List<String> out = new java.util.ArrayList<>();
        for (Object o : list) {
            if (o != null && !String.valueOf(o).isBlank()) {
                out.add(String.valueOf(o).trim());
            }
        }
        return out;
    }

    /**
     * 触发一次恢复（危险操作：必须显式 {@code confirm=true}）。
     *
     * @param params 恢复参数
     * @return 是否受理
     */
    @Operation(summary = "触发恢复")
    @Permission("admin")
    @PostMapping("/restore")
    public ReturnResult<Boolean> restore(@RequestBody DatabaseBackupService.RestoreParams params) {
        return call("触发恢复", () -> {
            databaseBackupService.triggerRestore(params);
            return true;
        });
    }

    /**
     * 只读预览恢复脚本前若干条语句（不执行、不落操作日志；仅 .sql）。
     *
     * @param target 脚本路径
     * @param limit  最多返回条数（默认 5）
     * @return 预览行
     */
    @Operation(summary = "预览恢复脚本语句")
    @GetMapping("/restore/preview")
    public ReturnResult<java.util.List<java.util.Map<String, Object>>> previewScript(
            @RequestParam String target,
            @RequestParam(defaultValue = "5") int limit) {
        return call("预览恢复脚本", () -> databaseBackupService.previewScript(target, limit));
    }

    /**
     * 恢复前预检 / 试运行（只读或事务内回滚，不落业务数据）。
     *
     * @param params 预检参数
     * @return 预检结果
     */
    @Operation(summary = "恢复预检/试运行")
    @PostMapping("/preflight")
    public ReturnResult<RestorePreflight.PreflightResult> preflight(
            @RequestBody DatabaseBackupService.PreflightParams params) {
        return call("恢复预检", () -> databaseBackupService.preflight(params));
    }

    /**
     * 离线校验备份产物完整性（按清单核对字节数与 SHA-256）。
     *
     * @param target 备份目录、.sql 脚本或 .zip 归档路径
     * @return 校验结果
     */
    @Operation(summary = "校验备份产物")
    @PostMapping("/verify")
    public ReturnResult<BackupVerifier.VerificationResult> verify(@RequestParam String target) {
        return call("校验备份产物", () -> databaseBackupService.verify(target));
    }

    /**
     * 删除备份产物（仅限备份目录内 {@code database-*} 命名空间与 manifest）。
     *
     * @param target 相对备份根目录的路径
     * @return 删除的文件数
     */
    @Operation(summary = "删除备份产物")
    @Permission("admin")
    @DeleteMapping("/files")
    public ReturnResult<Integer> delete(@RequestParam String target) {
        return call("删除备份产物", () -> databaseBackupService.deleteBackup(target));
    }

    /**
     * 备份 / 恢复进度实时流（SSE）。
     *
     * @return SSE 流
     */
    @Operation(summary = "备份进度实时流(SSE)")
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> stream() {
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .body(backupEventStreamRegistry.subscribe());
    }

    /**
     * 统一异常包装。
     *
     * @param action   操作描述
     * @param supplier 业务调用
     * @param <T>      返回类型
     * @return 响应
     */
    private <T> ReturnResult<T> call(String action, Supplier<T> supplier) {
        try {
            return ReturnResult.ok(supplier.get());
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ReturnResult.error(e.getMessage());
        } catch (Exception e) {
            log.error("[database-backup] {}失败", action, e);
            return ReturnResult.error(action + "失败: " + e.getMessage());
        }
    }
}
