package com.chua.starter.datapool.support.backup;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chua.common.support.task.backup.BackupHistoryRecord;
import com.chua.common.support.task.backup.BackupHistoryStore;
import com.chua.common.support.task.backup.BackupResult;
import com.chua.starter.datapool.support.entity.MsBackupTask;
import com.chua.starter.datapool.support.entity.MsBackupTaskItem;
import com.chua.starter.datapool.support.mapper.MsBackupTaskItemMapper;
import com.chua.starter.datapool.support.mapper.MsBackupTaskMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 数据库备份任务队列。
 *
 * <p><strong>为什么用表而不是内存队列</strong>：备份是长任务，进程重启/发版都会打断；
 * 状态只放内存等于重启即丢。这里每次请求落 {@code ms_backup_task}，每张表落
 * {@code ms_backup_task_item}，后台定时扫描 PENDING 任务执行，状态可恢复、可审计。</p>
 *
 * <p><strong>不破坏现有单任务</strong>：worker 仍走 {@link DatabaseBackupService#runBackupNow}
 * 的同一把单任务锁；手动「立即备份」在跑时 worker 抢不到锁，把任务放回 PENDING
 * 30 秒后重试，不会产生第二个并发备份。</p>
 *
 * <p><strong>A / B 两种中断策略</strong>：
 * <ul>
 *   <li>{@code RESUME}（B）：按表续跑，已完成（DONE）的表跳过；每张表是独立备份批次，
 *       因此恢复后的表不是中断前同一快照（分段快照）。</li>
 *   <li>{@code RESTART}（A）：中断/失败重试时把全部表重置为 PENDING，整任务从头重跑。</li>
 * </ul>
 * </p>
 *
 * <p><strong>取任务策略</strong>：默认串行立即执行——一轮扫描里连续把可执行任务跑完，
 * 上一个结束立刻开始下一个；配置 {@link BackupQueueSettings} 为 {@code INTERVAL} 时，
 * 每个任务结束后写 {@code task_next_run_at = now + 间隔秒}，到点才取下一个。
 * 队列只承载未完成的任务（PENDING / RUNNING），任务进入终态后由
 * {@link #finish} 写一条 {@code ms_backup_history} 记录，页面「备份记录」里查看。</p>
 *
 * @author CH
 * @since 2026/12/02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BackupQueueService {

    public static final String PENDING = "PENDING";
    public static final String RUNNING = "RUNNING";
    public static final String SUCCESS = "SUCCESS";
    public static final String FAILED = "FAILED";
    public static final String INTERRUPTED = "INTERRUPTED";
    public static final String CANCELLED = "CANCELLED";

    public static final String ITEM_PENDING = "PENDING";
    public static final String ITEM_DONE = "DONE";
    public static final String ITEM_FAILED = "FAILED";

    public static final String MODE_RESUME = "RESUME";
    public static final String MODE_RESTART = "RESTART";

    /** 重试退避（秒）：worker 抢不到单任务锁时使用 */
    private static final long RETRY_DELAY_SECONDS = 30L;

    /** 单轮最多连续执行的任务数，避免任务异常堆积时无限循环 */
    private static final int MAX_TASKS_PER_ROUND = 50;

    /** 合并任务文件名时间戳（不可变且线程安全，类级复用避免逐任务重解析） */
    private static final DateTimeFormatter TASK_STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /**
     * 队列的按表子任务不逐表写备份记录：按表批次是队列的内部进度，
     * 任务收口时由 {@link #finish} 汇总成一条备份记录。
     */
    private static final BackupHistoryStore NOOP_STORE = new BackupHistoryStore() {
        @Override
        public void append(BackupHistoryRecord record) {
            // 队列子任务不写历史
        }

        @Override
        public List<BackupHistoryRecord> list(int limit) {
            return List.of();
        }
    };

    private final MsBackupTaskMapper taskMapper;
    private final MsBackupTaskItemMapper itemMapper;
    private final DatabaseBackupService backupService;
    private final BackupQueueSettings queueSettings;
    private final DbBackupHistoryStore historyStore;
    private final ObjectMapper objectMapper;
    private final BackupOperLogRecorder operLogRecorder;

    /**
     * 队列任务的触发身份（操作人/IP/请求地址）。
     *
     * <p>任务在定时扫描线程执行，那时已经拿不到请求；入队/重试时先捕获，
     * 收口时再随结果一起写进数据源操作日志。进程重启后表里的任务没有这份身份，
     * 按「无操作人」处理（不伪造）。</p>
     */
    private final Map<Long, BackupOperLogRecorder.OperLogContext> taskContexts = new ConcurrentHashMap<>();

    private final AtomicBoolean ticking = new AtomicBoolean(false);

    /**
     * 入队唤醒线程：新任务入队后立刻跑一轮扫描，不必等定时扫描周期。
     * 守护线程，宿主关闭即随 JVM 退出；单线程保证队列全串行。
     */
    private final ExecutorService wakeup = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
            new java.util.concurrent.LinkedBlockingQueue<>(), runnable -> {
        Thread thread = new Thread(runnable, "backup-queue-wakeup");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 关闭唤醒线程。
     */
    @PreDestroy
    public void shutdown() {
        wakeup.shutdownNow();
    }

    /**
     * 启动恢复：上一个进程留下的 RUNNING 行视为中断。
     * RESUME 保留已完成表，RESTART 重置全部表；两者都重新排队。
     */
    @PostConstruct
    public void recoverInterrupted() {
        try {
            List<MsBackupTask> running = taskMapper.selectList(new LambdaQueryWrapper<MsBackupTask>()
                    .eq(MsBackupTask::getTaskStatus, RUNNING));
            for (MsBackupTask task : running) {
                if (MODE_RESTART.equalsIgnoreCase(task.getTaskResumeMode())) {
                    resetItems(task.getId());
                } else {
                    itemMapper.update(null, new LambdaUpdateWrapper<MsBackupTaskItem>()
                            .eq(MsBackupTaskItem::getTaskId, task.getId())
                            .eq(MsBackupTaskItem::getItemStatus, ITEM_FAILED)
                            .set(MsBackupTaskItem::getItemStatus, ITEM_PENDING)
                            .set(MsBackupTaskItem::getItemError, null));
                }
                task.setTaskStatus(PENDING);
                task.setTaskStartedAt(null);
                task.setTaskNextRunAt(LocalDateTime.now());
                task.setTaskError("上次执行中断，已重新排队");
                taskMapper.updateById(task);
            }
            if (!running.isEmpty()) {
                log.warn("[backup-queue] 启动恢复：{} 个中断任务已重新排队", running.size());
            }
        } catch (Exception e) {
            log.warn("[backup-queue] 启动恢复失败: {}", e.getMessage());
        }
    }

    /**
     * 创建一个队列任务。
     *
     * @param request    备份请求（目标、选表、结构/数据）
     * @param resumeMode RESUME（按表续跑）/ RESTART（整任务重跑）
     * @return 已落库的任务
     */
    public MsBackupTask enqueue(DatabaseBackupService.BackupRequest request, String resumeMode) {
        MsBackupTask task = new MsBackupTask();
        task.setTaskDatasourceId(request.datasourceId());
        task.setTaskTables(writeTables(request.tables()));
        task.setTaskIncludeData(request.includeData() ? 1 : 0);
        task.setTaskResumeMode(normalizeMode(resumeMode));
        task.setTaskStatus(PENDING);
        task.setTaskAttempt(0);
        task.setTaskNextRunAt(LocalDateTime.now());
        task.setCreateTime(LocalDateTime.now());
        task.setUpdateTime(LocalDateTime.now());
        taskMapper.insert(task);
        taskContexts.put(task.getId(), operLogRecorder.capture());
        if (!request.tables().isEmpty()) {
            insertItems(task.getId(), request.tables());
        }
        log.info("[backup-queue] 入队 task={} datasource={} tables={} mode={}",
                task.getId(), request.datasourceId(), request.tables().size(), task.getTaskResumeMode());
        // 默认串行立即执行：入队后马上唤醒扫描，不等定时周期
        wakeup.execute(this::tick);
        return task;
    }

    /**
     * 把任务下已完成的各表备份脚本按表顺序合并成一个 SQL，供现有恢复入口使用。
     *
     * <p>每张表是独立备份批次（分段快照），合并只是把脚本按顺序拼在一起，
     * 不改变各表脚本内容；合并文件落在备份根目录的 {@code merged/} 下，
     * 与恢复入口的路径白名单一致。</p>
     *
     * @param taskId 任务 ID
     * @return taskId / tables / bytes / scriptFile
     */
    public Map<String, Object> mergeTask(Long taskId) {
        MsBackupTask task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new IllegalArgumentException("任务不存在: " + taskId);
        }
        List<MsBackupTaskItem> done = itemsOf(taskId).stream()
                .filter(item -> ITEM_DONE.equals(item.getItemStatus()))
                .filter(item -> item.getBackupPath() != null && !item.getBackupPath().isBlank())
                .toList();
        if (done.isEmpty()) {
            throw new IllegalStateException("任务下没有已完成的表备份，无法合并");
        }
        Path root = backupService.backupRoot().toAbsolutePath().normalize();
        try {
            Path dir = root.resolve("merged").normalize();
            if (!dir.startsWith(root)) {
                throw new IllegalStateException("合并目录越界");
            }
            Files.createDirectories(dir);
            String name = "task-" + taskId + "-"
                    + TASK_STAMP.withLocale(java.util.Locale.getDefault(java.util.Locale.Category.FORMAT))
                    .format(LocalDateTime.now()) + ".sql";
            Path out = dir.resolve(name).normalize();
            if (!out.startsWith(root)) {
                throw new IllegalStateException("合并文件越界");
            }
            int tables = 0;
            try (BufferedWriter writer = Files.newBufferedWriter(out, StandardCharsets.UTF_8)) {
                writer.write("-- 数据库备份任务合并脚本");
                writer.newLine();
                writer.write("-- 任务 ID: " + taskId);
                writer.newLine();
                writer.write("-- 生成时间: " + LocalDateTime.now());
                writer.newLine();
                writer.write("-- 说明: 由按表备份脚本按表名顺序拼接，各表为独立快照");
                writer.newLine();
                writer.newLine();
                for (MsBackupTaskItem item : done) {
                    Path itemDir = Path.of(item.getBackupPath()).toAbsolutePath().normalize();
                    if (!itemDir.startsWith(root)) {
                        continue;
                    }
                    Path sql = itemDir.resolve("database.sql").normalize();
                    if (!sql.startsWith(root) || !Files.isRegularFile(sql)) {
                        continue;
                    }
                    writer.write("-- ===== table: " + item.getTableName() + " =====");
                    writer.newLine();
                    try (BufferedReader reader = Files.newBufferedReader(sql, StandardCharsets.UTF_8)) {
                        char[] buf = new char[8192];
                        int len;
                        while ((len = reader.read(buf)) > 0) {
                            writer.write(buf, 0, len);
                        }
                    }
                    writer.newLine();
                    tables++;
                }
            }
            if (tables == 0) {
                Files.deleteIfExists(out);
                throw new IllegalStateException("已完成的表备份文件都不存在，无法合并");
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("taskId", taskId);
            result.put("tables", tables);
            result.put("bytes", Files.size(out));
            result.put("scriptFile", out.toString());
            return result;
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("合并备份脚本失败: " + e.getMessage(), e);
        }
    }

    /**
     * 队列里还没结束的任务（PENDING / RUNNING）。
     *
     * <p>队列只承载未完成的工作；任务一旦进入终态（成功/失败/取消），
     * 它会作为一条备份记录出现在 {@code ms_backup_history} 里，
     * 不再占用队列视图。</p>
     *
     * @param limit 最多返回条数
     * @return 未完成任务列表（按 ID 升序，先来先跑）
     */
    public List<MsBackupTask> list(int limit) {
        int size = limit <= 0 ? 20 : Math.min(limit, 100);
        return taskMapper.selectList(new LambdaQueryWrapper<MsBackupTask>()
                .in(MsBackupTask::getTaskStatus, PENDING, RUNNING)
                .orderByAsc(MsBackupTask::getId)
                .last("LIMIT " + size));
    }

    /**
     * 可重试的近期失败任务（FAILED / CANCELLED）。
     *
     * <p>失败或取消的任务会从队列视图消失、只留一条备份记录，用户因此找不到
     * 「重试」入口；这里把最近的一批终态失败任务单独列出来供页面重试，
     * 与 {@link #retry(Long)} 配套（成功任务不在此列，重试无意义）。</p>
     *
     * @param limit 最多返回条数
     * @return 失败/取消任务列表（按 ID 倒序，最近优先）
     */
    public List<MsBackupTask> retryable(int limit) {
        int size = limit <= 0 ? 10 : Math.min(limit, 50);
        return taskMapper.selectList(new LambdaQueryWrapper<MsBackupTask>()
                .in(MsBackupTask::getTaskStatus, FAILED, CANCELLED)
                .orderByDesc(MsBackupTask::getId)
                .last("LIMIT " + size));
    }

    /**
     * 任务进度：总表数 / 已完成 / 失败 / 待执行。
     *
     * @param taskId 任务 ID
     * @return 进度计数
     */
    public Map<String, Object> progress(Long taskId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", itemMapper.selectCount(new LambdaQueryWrapper<MsBackupTaskItem>()
                .eq(MsBackupTaskItem::getTaskId, taskId)));
        out.put("done", itemMapper.selectCount(new LambdaQueryWrapper<MsBackupTaskItem>()
                .eq(MsBackupTaskItem::getTaskId, taskId).eq(MsBackupTaskItem::getItemStatus, ITEM_DONE)));
        out.put("failed", itemMapper.selectCount(new LambdaQueryWrapper<MsBackupTaskItem>()
                .eq(MsBackupTaskItem::getTaskId, taskId).eq(MsBackupTaskItem::getItemStatus, ITEM_FAILED)));
        out.put("pending", itemMapper.selectCount(new LambdaQueryWrapper<MsBackupTaskItem>()
                .eq(MsBackupTaskItem::getTaskId, taskId).eq(MsBackupTaskItem::getItemStatus, ITEM_PENDING)));
        // 失败表清单：前端展开行直接列出并支持按表重试，不必再为每张失败表起一个请求
        out.put("failedTables", itemMapper.selectList(new LambdaQueryWrapper<MsBackupTaskItem>()
                        .eq(MsBackupTaskItem::getTaskId, taskId).eq(MsBackupTaskItem::getItemStatus, ITEM_FAILED)
                        .orderByAsc(MsBackupTaskItem::getId))
                .stream().map(item -> {
                    Map<String, Object> one = new LinkedHashMap<>();
                    one.put("tableName", item.getTableName());
                    one.put("error", item.getItemError());
                    return one;
                }).toList());
        return out;
    }

    /**
     * 只重试指定失败表（其余表状态不动）；表名为空时等价于整任务 {@link #retry(Long)}。
     *
     * <p>与整任务重试共用同一重置逻辑，差别只在置为待执行的表集合：整任务按 A/B 策略，
     * 按表只放行点名的失败/跳过表，已完成表保持 DONE 不重跑。点名表不存在或非失败态时
     * 明确拒绝（返回 false），不静默放行整任务。</p>
     *
     * @param taskId 任务 ID
     * @param tables 指定的表名列表（为空走整任务重试）
     * @return 是否受理
     */
    public boolean retryTables(Long taskId, java.util.List<String> tables) {
        if (tables == null || tables.isEmpty()) {
            return retry(taskId);
        }
        MsBackupTask task = taskMapper.selectById(taskId);
        if (task == null || RUNNING.equals(task.getTaskStatus()) || SUCCESS.equals(task.getTaskStatus())) {
            return false;
        }
        java.util.List<String> wanted = tables.stream()
                .filter(t -> t != null && !t.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        if (wanted.isEmpty()) {
            return retry(taskId);
        }
        int updated = itemMapper.update(null, new LambdaUpdateWrapper<MsBackupTaskItem>()
                .eq(MsBackupTaskItem::getTaskId, taskId)
                .in(MsBackupTaskItem::getTableName, wanted)
                .in(MsBackupTaskItem::getItemStatus, ITEM_FAILED, "SKIPPED")
                .set(MsBackupTaskItem::getItemStatus, ITEM_PENDING)
                .set(MsBackupTaskItem::getItemError, null));
        if (updated == 0) {
            return false;
        }
        task.setTaskStatus(PENDING);
        task.setTaskError(null);
        task.setTaskStartedAt(null);
        task.setTaskFinishedAt(null);
        task.setTaskNextRunAt(LocalDateTime.now());
        taskMapper.updateById(task);
        taskContexts.put(taskId, operLogRecorder.capture());
        wakeup.execute(this::tick);
        return true;
    }

    /**
     * 重新排队一个失败/中断/取消的任务：按任务自身的 A/B 策略重置表状态。
     *
     * @param taskId 任务 ID
     * @return 是否受理
     */
    public boolean retry(Long taskId) {
        MsBackupTask task = taskMapper.selectById(taskId);
        if (task == null || RUNNING.equals(task.getTaskStatus()) || SUCCESS.equals(task.getTaskStatus())) {
            return false;
        }
        if (MODE_RESTART.equalsIgnoreCase(task.getTaskResumeMode())) {
            resetItems(taskId);
        } else {
            itemMapper.update(null, new LambdaUpdateWrapper<MsBackupTaskItem>()
                    .eq(MsBackupTaskItem::getTaskId, taskId)
                    .in(MsBackupTaskItem::getItemStatus, ITEM_FAILED, "SKIPPED")
                    .set(MsBackupTaskItem::getItemStatus, ITEM_PENDING)
                    .set(MsBackupTaskItem::getItemError, null));
        }
        task.setTaskStatus(PENDING);
        task.setTaskError(null);
        task.setTaskStartedAt(null);
        task.setTaskFinishedAt(null);
        task.setTaskNextRunAt(LocalDateTime.now());
        taskMapper.updateById(task);
        taskContexts.put(taskId, operLogRecorder.capture());
        return true;
    }

    /**
     * 取消一个尚未开始的任务。
     *
     * @param taskId 任务 ID
     * @return 是否受理
     */
    public boolean cancel(Long taskId) {
        int updated = taskMapper.update(null, new LambdaUpdateWrapper<MsBackupTask>()
                .eq(MsBackupTask::getId, taskId)
                .eq(MsBackupTask::getTaskStatus, PENDING)
                .set(MsBackupTask::getTaskStatus, CANCELLED)
                .set(MsBackupTask::getTaskFinishedAt, LocalDateTime.now()));
        if (updated > 0) {
            recordCancelLog(taskId);
        }
        return updated > 0;
    }

    /**
     * 记一条「取消队列任务」的操作日志（异步写入数据源操作日志）。
     *
     * @param taskId 任务 ID
     */
    private void recordCancelLog(Long taskId) {
        try {
            BackupOperLogRecorder.OperLogContext context = taskContexts.remove(taskId);
            MsBackupTask task = taskMapper.selectById(taskId);
            Long datasourceId = task == null ? null : task.getTaskDatasourceId();
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    datasourceId,
                    "BACKUP",
                    "取消备份任务",
                    backupService.dbNameOf(datasourceId),
                    "队列任务 #" + taskId + " 已取消（尚未开始执行）",
                    1,
                    0L));
        } catch (RuntimeException e) {
            log.warn("[backup-queue] task={} 记录取消操作日志失败: {}", taskId, e.getMessage());
        }
    }

    /**
     * 定时扫描：按调度策略连续领取可执行的 PENDING 任务。
     *
     * <p>默认串行立即执行：一轮里把当前可执行任务全部跑完（上限
     * {@link #MAX_TASKS_PER_ROUND} 防异常堆积），每个任务结束立刻取下一个；
     * {@code INTERVAL} 策略下每跑完一个任务就给它写入下次可执行时间，
     * 于是循环在第二次取任务时自然取不到，等下一个扫描周期到点再跑。</p>
     */
    @Scheduled(fixedDelayString = "${plugin.backup.queue.interval-ms:30000}")
    public void tick() {
        if (!ticking.compareAndSet(false, true)) {
            return;
        }
        try {
            for (int i = 0; i < MAX_TASKS_PER_ROUND; i++) {
                if (!runOnce()) {
                    break;
                }
            }
        } catch (Exception e) {
            log.warn("[backup-queue] 扫描任务失败: {}", e.getMessage());
        } finally {
            ticking.set(false);
        }
    }

    /**
     * 领取并执行一个可执行任务。
     *
     * @return true=执行了一个任务（可以继续取下一个）；false=当前没有可执行任务
     */
    private boolean runOnce() {
        LocalDateTime now = LocalDateTime.now();
        MsBackupTask task = taskMapper.selectOne(new LambdaQueryWrapper<MsBackupTask>()
                .eq(MsBackupTask::getTaskStatus, PENDING)
                .and(w -> w.isNull(MsBackupTask::getTaskNextRunAt).or().le(MsBackupTask::getTaskNextRunAt, now))
                .orderByAsc(MsBackupTask::getId)
                .last("LIMIT 1"));
        if (task == null) {
            return false;
        }
        int claimed = taskMapper.update(null, new LambdaUpdateWrapper<MsBackupTask>()
                .eq(MsBackupTask::getId, task.getId())
                .eq(MsBackupTask::getTaskStatus, PENDING)
                .set(MsBackupTask::getTaskStatus, RUNNING)
                .set(MsBackupTask::getTaskStartedAt, now)
                .set(MsBackupTask::getTaskNextRunAt, null)
                .setSql("task_attempt = task_attempt + 1"));
        if (claimed == 0) {
            // 被其它实例抢先领取：本轮不再重试，交给下一个扫描周期
            return false;
        }
        // update wrapper 只写了库，内存对象还是领取前的快照：这里同步，
        // 否则 finish()->recordHistory() 读到 taskStartedAt=null，备份记录的 start_time 恒为空，
        // 「相对时间」列与 deriveScriptFile 都拿不到开始时间。
        task.setTaskStatus(RUNNING);
        task.setTaskStartedAt(now);
        execute(task);
        return true;
    }

    private void execute(MsBackupTask task) {
        List<MsBackupTaskItem> items = itemsOf(task.getId());
        if (items.isEmpty()) {
            List<String> tables;
            try {
                tables = backupService.listTables(requestOf(task));
            } catch (Exception e) {
                finish(task, FAILED, "读取表清单失败: " + e.getMessage(), null, 0, 0L);
                return;
            }
            if (tables.isEmpty()) {
                finish(task, FAILED, "没有可备份的表", null, 0, 0L);
                return;
            }
            insertItems(task.getId(), tables);
            items = itemsOf(task.getId());
        }

        String lastPath = null;
        int fileCount = 0;
        long totalSize = 0L;
        for (MsBackupTaskItem item : items) {
            if (ITEM_DONE.equals(item.getItemStatus())) {
                if (item.getBackupPath() != null) {
                    lastPath = item.getBackupPath();
                }
                fileCount++;
                continue;
            }
            if (ITEM_FAILED.equals(item.getItemStatus())) {
                // RESUME 模式下失败表也重试；RESTART 已在 retry/recover 重置
                item.setItemStatus(ITEM_PENDING);
            }
            item.setStartedAt(LocalDateTime.now());
            item.setItemError(null);
            itemMapper.updateById(item);
            try {
                BackupResult result = backupService.runBackupNow(
                        new DatabaseBackupService.BackupRequest(
                                task.getTaskDatasourceId(),
                                List.of(item.getTableName()),
                                task.getTaskIncludeData() == null || task.getTaskIncludeData() == 1),
                        NOOP_STORE);
                item.setFinishedAt(LocalDateTime.now());
                if (result != null && result.isSuccess()) {
                    item.setItemStatus(ITEM_DONE);
                    // 行数由引擎事件给出；这里只记批次产物，不把 fileCount 冒充行数
                    item.setItemRows(0L);
                    item.setBackupPath(result.getBackupPath() == null ? null : result.getBackupPath().toString());
                    lastPath = item.getBackupPath();
                    itemMapper.updateById(item);
                    fileCount++;
                    totalSize += Math.max(0L, result.getTotalSize());
                    log.info("[backup-queue] task={} table={} 完成 → {}", task.getId(), item.getTableName(), item.getBackupPath());
                } else {
                    String error = result == null ? "备份未返回结果" : result.getErrorMessage();
                    item.setItemStatus(ITEM_FAILED);
                    item.setItemError(error);
                    itemMapper.updateById(item);
                    finish(task, FAILED, "表 " + item.getTableName() + " 备份失败: " + error, lastPath, fileCount, totalSize);
                    return;
                }
            } catch (IllegalStateException busy) {
                // 手动备份/恢复正在执行：退回队列，稍后重试；不消耗表状态
                item.setItemStatus(ITEM_PENDING);
                item.setStartedAt(null);
                item.setFinishedAt(null);
                itemMapper.updateById(item);
                task.setTaskStatus(PENDING);
                task.setTaskStartedAt(null);
                task.setTaskNextRunAt(LocalDateTime.now().plusSeconds(RETRY_DELAY_SECONDS));
                task.setTaskError("等待当前备份任务结束");
                taskMapper.updateById(task);
                log.info("[backup-queue] task={} 等待单任务锁，{}s 后重试", task.getId(), RETRY_DELAY_SECONDS);
                return;
            } catch (Exception e) {
                item.setFinishedAt(LocalDateTime.now());
                item.setItemStatus(ITEM_FAILED);
                item.setItemError(e.getMessage());
                itemMapper.updateById(item);
                finish(task, FAILED, "表 " + item.getTableName() + " 备份异常: " + e.getMessage(), lastPath, fileCount, totalSize);
                return;
            }
        }
        finish(task, SUCCESS, null, lastPath, fileCount, totalSize);
    }

    /**
     * 任务收口：写终态、把完成情况落一条备份记录、按调度策略安排下一个任务。
     *
     * <p>任务进入终态后就不再属于队列，页面「备份记录」里用这条
     * {@code ms_backup_history} 记录查看产物与结果；队列视图里立即消失。</p>
     *
     * @param task       任务
     * @param status     终态（SUCCESS / FAILED）
     * @param error      失败原因
     * @param backupPath 最近一个表产物目录（成功时用于定位整任务产物）
     * @param fileCount  已完成表数量（成功产物批次）
     * @param totalSize  已完成批次总字节
     */
    private void finish(MsBackupTask task, String status, String error, String backupPath,
                        int fileCount, long totalSize) {
        LocalDateTime finishedAt = LocalDateTime.now();
        task.setTaskStatus(status);
        task.setTaskFinishedAt(finishedAt);
        task.setTaskError(error);
        if (backupPath != null) {
            task.setTaskBackupPath(backupPath);
        }
        taskMapper.updateById(task);
        // 顺序要紧：recordHistory 需要入队时捕获的操作人，recordOperLog 会把同一份上下文取出消费；
        // 若先记操作日志再记历史，操作人就只剩空值了。
        recordHistory(task, status, error, backupPath, fileCount, totalSize, finishedAt);
        // 备份成功后自动校验一次并回写历史（最佳努力，不改任务终态）
        // 注意：这里用 get 而不是 remove——操作人上下文还要交给 recordOperLog 消费
        if (SUCCESS.equals(status) && backupPath != null && !backupPath.isBlank()) {
            backupService.autoVerifyAndRecord(backupPath, taskContexts.get(task.getId()));
        }
        recordOperLog(task, status, error, fileCount);
        scheduleNextByPolicy();
        log.info("[backup-queue] task={} -> {} tables={} bytes={}", task.getId(), status, fileCount, totalSize);
    }

    /**
     * 把队列任务的终态写进数据源操作日志（异步）。
     *
     * <p>队列任务每张表是一个独立批次，若按表逐条写操作日志会把时间线刷成几十行；
     * 这里按<em>任务</em>收口写一条，范围与结果在明细里给出。</p>
     *
     * @param task      任务
     * @param status    终态
     * @param error     失败原因
     * @param fileCount 已完成表数量
     */
    private void recordOperLog(MsBackupTask task, String status, String error, int fileCount) {
        try {
            BackupOperLogRecorder.OperLogContext context = taskContexts.remove(task.getId());
            long cost = 0L;
            if (task.getTaskStartedAt() != null && task.getTaskFinishedAt() != null) {
                cost = Math.max(0L, java.time.Duration
                        .between(task.getTaskStartedAt(), task.getTaskFinishedAt()).toMillis());
            }
            StringBuilder detail = new StringBuilder("队列任务 #").append(task.getId())
                    .append("（").append(task.getTaskResumeMode()).append("）");
            Map<String, Object> counts = progress(task.getId());
            detail.append("；表 ").append(counts.getOrDefault("total", 0L)).append(" 张")
                    .append("，完成批次 ").append(fileCount);
            if (error != null && !error.isBlank()) {
                detail.append("；错误：").append(error);
            }
            Long datasourceId = task.getTaskDatasourceId();
            operLogRecorder.record(new BackupOperLogRecorder.OperLogEntry(
                    context,
                    datasourceId,
                    "BACKUP",
                    "备份（队列）",
                    backupService.dbNameOf(datasourceId),
                    detail.toString(),
                    SUCCESS.equals(status) ? 1 : 0,
                    cost));
        } catch (RuntimeException e) {
            // 留痕失败不影响任务状态：任务已经收口，日志缺一条不能把成功改写成失败
            log.warn("[backup-queue] task={} 记录操作日志失败: {}", task.getId(), e.getMessage());
        }
    }

    /**
     * 把队列任务的完成情况写成一条备份记录，供「备份记录」列表展示与恢复入口使用。
     *
     * @param task       任务
     * @param status     终态
     * @param error      失败原因
     * @param backupPath 产物目录
     * @param fileCount  完成表数量
     * @param totalSize  产物总字节
     * @param finishedAt 结束时间
     */
    private void recordHistory(MsBackupTask task, String status, String error, String backupPath,
                               int fileCount, long totalSize, LocalDateTime finishedAt) {
        try {
            LocalDateTime startedAt = task.getTaskStartedAt();
            long duration = startedAt == null ? 0L : Math.max(0L,
                    java.time.Duration.between(startedAt, finishedAt).toMillis());
            String dbName = backupService.dbNameOf(task.getTaskDatasourceId());
            List<String> tables = readTables(task.getTaskTables());
            // 只读不消费：同一份上下文还要给后面的 recordOperLog 用，这里只是借它取操作人。
            BackupOperLogRecorder.OperLogContext context = taskContexts.get(task.getId());
            DbBackupHistoryStore.useMeta(new DbBackupHistoryStore.HistoryMeta(
                    task.getTaskDatasourceId(),
                    tables.isEmpty() ? "database" : "table",
                    task.getTaskTables(),
                    "auto",
                    task.getTaskIncludeData() == null || task.getTaskIncludeData() == 1 ? 1 : 0,
                    context == null ? null : context.operator()));
            historyStore.append(new BackupHistoryRecord(
                    "queue-" + task.getId() + "-" + TASK_STAMP
                            .withLocale(java.util.Locale.getDefault(java.util.Locale.Category.FORMAT)).format(finishedAt),
                    dbName,
                    SUCCESS.equals(status),
                    backupPath,
                    null,
                    fileCount,
                    totalSize,
                    duration,
                    startedAt == null ? null : startedAt.toString(),
                    finishedAt.toString(),
                    error));
        } catch (Exception e) {
            // 记录是审计增强，失败只告警，不影响队列状态
            log.warn("[backup-queue] task={} 备份记录落库失败: {}", task.getId(), e.getMessage());
        } finally {
            DbBackupHistoryStore.clearMeta();
        }
    }

    /**
     * 按调度策略安排下一个任务：固定间隔时把当前所有到点的 PENDING 任务推到
     * {@code now + intervalSeconds}，于是本轮循环取不到任务、下轮到点再跑；
     * 立即执行（默认）不做任何事，循环继续取下一个。
     */
    private void scheduleNextByPolicy() {
        int interval = queueSettings.intervalSeconds();
        if (interval <= 0) {
            return;
        }
        LocalDateTime next = LocalDateTime.now().plusSeconds(interval);
        taskMapper.update(null, new LambdaUpdateWrapper<MsBackupTask>()
                .eq(MsBackupTask::getTaskStatus, PENDING)
                .and(w -> w.isNull(MsBackupTask::getTaskNextRunAt).or().lt(MsBackupTask::getTaskNextRunAt, next))
                .set(MsBackupTask::getTaskNextRunAt, next));
    }

    private List<MsBackupTaskItem> itemsOf(Long taskId) {
        return itemMapper.selectList(new LambdaQueryWrapper<MsBackupTaskItem>()
                .eq(MsBackupTaskItem::getTaskId, taskId)
                .orderByAsc(MsBackupTaskItem::getId));
    }

    private void insertItems(Long taskId, List<String> tables) {
        for (String table : tables) {
            MsBackupTaskItem item = new MsBackupTaskItem();
            item.setTaskId(taskId);
            item.setTableName(table);
            item.setItemStatus(ITEM_PENDING);
            item.setItemRows(0L);
            item.setCreateTime(LocalDateTime.now());
            itemMapper.insert(item);
        }
    }

    private void resetItems(Long taskId) {
        itemMapper.update(null, new LambdaUpdateWrapper<MsBackupTaskItem>()
                .eq(MsBackupTaskItem::getTaskId, taskId)
                .set(MsBackupTaskItem::getItemStatus, ITEM_PENDING)
                .set(MsBackupTaskItem::getItemError, null)
                .set(MsBackupTaskItem::getBackupPath, null)
                .set(MsBackupTaskItem::getStartedAt, null)
                .set(MsBackupTaskItem::getFinishedAt, null));
    }

    private DatabaseBackupService.BackupRequest requestOf(MsBackupTask task) {
        return new DatabaseBackupService.BackupRequest(
                task.getTaskDatasourceId(),
                readTables(task.getTaskTables()),
                task.getTaskIncludeData() == null || task.getTaskIncludeData() == 1);
    }

    private String writeTables(List<String> tables) {
        if (tables == null || tables.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(tables);
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> readTables(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> tables = objectMapper.readValue(json, new TypeReference<List<String>>() {
            });
            return tables == null ? List.of() : tables;
        } catch (Exception e) {
            return List.of();
        }
    }

    private String normalizeMode(String mode) {
        return MODE_RESTART.equalsIgnoreCase(mode) ? MODE_RESTART : MODE_RESUME;
    }
}
