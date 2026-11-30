package com.chua.starter.filesystem.support.collab;

import com.chua.common.support.task.timer.Timer;
import com.chua.common.support.task.timer.TimerTask;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * 协同文档定时落盘。
 *
 * <p><b>为什么是「定时落盘」而不是「每次写就落库」。</b>协同是快照式的：一次保存就是
 * 一整份文档内容（Univer 工作簿 JSON 动辄几百 KB），而编辑器现在是「空闲 3s 自动保存」。
 * 若每次保存都同步落库，就等于用磁盘 IO 给编辑速度设上限，还多出一堆写放大。
 * 这里保持 {@link FileCollabStore} 为唯一读写入口（内存态、零阻塞），
 * 由一个时间轮任务按 {@code plugin.filesystem.collab.persist-seconds} 定期把<b>有变化</b>
 * 的整库刷到磁盘；空闲时因为脏标记为空，一个字节都不写。</p>
 *
 * <p><b>丢数据的窗口</b>：进程被 kill 时，最近一次落盘之后的改动会丢。窗口大小 =
 * 落盘间隔（默认 30s），且下面三条兜底让它不会更差：</p>
 * <ol>
 *   <li>正常关闭（Spring 销毁 Bean）时 {@link #flushNow()} 补一次；</li>
 *   <li>落盘失败会重新标脏，下一轮重试，不会把这次改动吞掉；</li>
 *   <li>写盘是「先写临时文件再原子替换」，中途断电最坏是保留上一份完整文件，
 *       不会出现半截 JSON 导致下次启动整库读不出来。</li>
 * </ol>
 *
 * <p>容忍「磁盘上没有过文件」：首次启动就是空库，不会报错。</p>
 *
 * <p><b>内容寻址备份</b>：每次保存还会把快照交给本类的有界备份队列（守护线程消费），
 * 写成 {@code backups/<sha256(id) 前16位>/<sha256(内容) 前32位>.snap} +
 * {@code index.json}，保留最近 20 个版本与最近 30 天每日一份的并集。历史列表
 * （内存上限 {@code FileCollabStore.MAX_HISTORY}）淘汰旧版本后仍可按版本回退。
 * 备份与整库落盘是两条线：备份失败只影响回退能力，不影响当前内容。</p>
 *
 * @author Buffy
 * @since 2026/11/06
 */
@Slf4j
public class FileCollabPersistence implements FileCollabStore.BackupSink {

    /**
     * 落盘文件格式版本（后续字段变更时用于迁移判断）
     */
    private static final int FORMAT_VERSION = 1;

    /**
     * 备份索引文件名（每个文档目录一份）
     */
    private static final String BACKUP_INDEX_FILE = "index.json";

    /**
     * 备份索引格式版本
     */
    private static final int BACKUP_INDEX_VERSION = 1;

    /**
     * 备份保留策略：最近 N 个版本
     */
    private static final int BACKUP_KEEP_RECENT = 20;

    /**
     * 备份保留策略：最近 N 天每天保留一份
     */
    private static final int BACKUP_KEEP_DAYS = 30;

    /**
     * 备份队列默认容量（有界：队列满时丢弃本次备份，不阻塞保存）
     */
    private static final int DEFAULT_BACKUP_QUEUE_SIZE = 64;

    /**
     * 协同文档存储器（内存态，唯一读写入口）
     */
    private final FileCollabStore store;

    /**
     * 落盘文件路径
     */
    private final Path file;

    /**
     * 落盘间隔（秒）
     */
    private final long intervalSeconds;

    /**
     * 是否启用（关掉时 {@link #start()} 不装载、不调度，等于回到纯内存态）
     */
    private final boolean enabled;

    /**
     * 内容寻址备份根目录
     */
    private final Path backupRoot;

    /**
     * 是否启用快照备份
     */
    private final boolean backupEnabled;

    /**
     * 备份队列（有界）：保存主链路只 offer，磁盘 IO 由备份线程消费
     */
    private final BlockingQueue<BackupTask> backupQueue;

    /**
     * 已彻底删除的文档号：删除后到达的备份任务直接丢弃，不再把目录写回来
     */
    private final Set<String> purgedIds = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * 备份线程是否继续消费
     */
    private volatile boolean backupRunning;

    /**
     * 备份线程（守护线程，不阻止进程退出）
     */
    private Thread backupWorker;

    /**
     * 时间轮（与上传任务同一套 {@link Timer}，不另起线程池）
     */
    private final Timer timer = Timer.newTimer(64, 100, TimeUnit.MILLISECONDS);

    /**
     * 定时落盘句柄（关闭时取消）
     */
    private TimerTask flushTask;

    /**
     * JSON 序列化器：快照里有未知字段时忽略，便于版本前后兼容
     */
    private final ObjectMapper mapper = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    /**
     * 构造。
     *
     * @param store           协同文档存储器
     * @param file            落盘文件路径（父目录不存在会自动创建）
     * @param intervalSeconds 落盘间隔（秒；≤0 时按 30 秒）
     */
    public FileCollabPersistence(FileCollabStore store, Path file, long intervalSeconds) {
        this(store, file, intervalSeconds, true);
    }

    /**
     * 构造。
     *
     * @param store           协同文档存储器
     * @param file            落盘文件路径（父目录不存在会自动创建）
     * @param intervalSeconds 落盘间隔（秒；≤0 时按 30 秒）
     * @param enabled         是否启用落盘
     */
    public FileCollabPersistence(FileCollabStore store, Path file, long intervalSeconds, boolean enabled) {
        this(store, file, intervalSeconds, enabled, defaultBackupRoot(file),
                DEFAULT_BACKUP_QUEUE_SIZE, enabled);
    }

    /**
     * 构造（含内容寻址备份）。
     *
     * @param store           协同文档存储器
     * @param file            落盘文件路径（父目录不存在会自动创建）
     * @param intervalSeconds 落盘间隔（秒；≤0 时按 30 秒）
     * @param enabled         是否启用整库落盘
     * @param backupRoot      备份根目录（null 时取落盘文件同级的 {@code backups/}）
     * @param backupQueueSize 备份队列容量（≤0 按默认 256）
     * @param backupEnabled   是否启用快照备份
     */
    public FileCollabPersistence(FileCollabStore store, Path file, long intervalSeconds, boolean enabled,
                                 Path backupRoot, int backupQueueSize, boolean backupEnabled) {
        this.store = store;
        this.file = file;
        this.intervalSeconds = intervalSeconds > 0 ? intervalSeconds : 30L;
        this.enabled = enabled;
        this.backupRoot = backupRoot == null ? defaultBackupRoot(file) : backupRoot;
        this.backupEnabled = backupEnabled;
        int capacity = backupQueueSize > 0 ? backupQueueSize : DEFAULT_BACKUP_QUEUE_SIZE;
        this.backupQueue = new ArrayBlockingQueue<>(Math.max(16, capacity));
        store.setBackupSink(this);
    }

    /**
     * 备份根目录缺省值：与落盘文件同级的 {@code backups/}。
     *
     * @param file 落盘文件
     * @return 备份根目录
     */
    private static Path defaultBackupRoot(Path file) {
        Path parent = file == null ? null : file.toAbsolutePath().getParent();
        return parent == null ? Paths.get("data", "file-collab", "backups") : parent.resolve("backups");
    }

    /**
     * 启动：先装载磁盘内容，再按间隔调度定时落盘。
     *
     * <p>装载失败（文件损坏 / 权限不足）只告警不中断：协同面板仍可用，
     * 只是从空库开始；损坏文件会改名留档，避免被下一轮落盘直接覆盖掉。</p>
     */
    public void start() {
        if (backupEnabled) {
            startBackupWorker();
        }
        if (!enabled) {
            log.info("[FileCollab] 定时落盘未启用（plugin.filesystem.collab.persist-enable=false）");
            return;
        }
        load();
        long period = Math.max(1L, intervalSeconds);
        // 首轮延后一个周期再跑：避免刚启动就与装载/预热抢 IO
        this.flushTask = timer.scheduleAtFixedRate(this::flushIfDirty, period, period, TimeUnit.SECONDS);
        log.info("[FileCollab] 定时落盘已启用: file={} interval={}s", file, period);
    }

    /**
     * 停止定时任务并补一次落盘（Bean 销毁时调用）。
     */
    @jakarta.annotation.PreDestroy
    public void shutdown() {
        stop();
        if (enabled) {
            // 正常关闭：把最后一轮改动补上；被 kill -9 时靠间隔内的定时落盘兜底
            flushNow();
        }
        // 备份线程放在整库落盘之后停：尽量把已入队的快照写完，最多等 6s
        stopBackupWorker();
    }

    /**
     * 停止定时任务（仅取消调度，不落盘）。
     */
    public void stop() {
        if (flushTask != null) {
            try {
                TimerTask handle = flushTask;
                flushTask = null;
                timer.cancel(handle);
            } catch (Exception e) {
                log.debug("[FileCollab] 取消落盘任务失败（忽略）: {}", e.getMessage());
            }
        }
    }

    /**
     * 从磁盘装载（不存在则视为空库）。
     */
    public void load() {
        if (!Files.exists(file)) {
            log.info("[FileCollab] 未发现落盘文件，按空库启动: {}", file);
            return;
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            if (json.isBlank()) {
                log.warn("[FileCollab] 落盘文件为空，按空库启动: {}", file);
                return;
            }
            StoreFile data = mapper.readValue(json, StoreFile.class);
            store.replaceAll(data.collabs(), data.history(), data.dirs(), data.archived(), data.trashed());
            log.info("[FileCollab] 已从磁盘装载协同文档 {} 份（历史 {} 份文档，目录 {} 个，归档 {}，回收桶 {}）: {}",
                    store.size(), data.history() == null ? 0 : data.history().size(),
                    data.dirs() == null ? 0 : data.dirs().size(),
                    data.archived() == null ? 0 : data.archived().size(),
                    data.trashed() == null ? 0 : data.trashed().size(), file);
        } catch (Exception e) {
            archiveBrokenFile();
            log.error("[FileCollab] 落盘文件解析失败，已按空库启动（原文件改名留档）: {} ({})",
                    file, e.getMessage());
        }
    }

    /**
     * 有改动就落盘（定时任务入口）。
     */
    public void flushIfDirty() {
        if (!store.consumeDirty()) {
            return;
        }
        write();
    }

    /**
     * 立即落盘（关停时调用；无改动时不写）。
     */
    public void flushNow() {
        if (!store.consumeDirty()) {
            return;
        }
        write();
    }

    /**
     * 落盘文件路径（供日志 / 运维核对）。
     *
     * @return 路径
     */
    public Path getFile() {
        return file;
    }

    /**
     * 真正写盘：先写临时文件，再原子替换。
     */
    private void write() {
        Path parent = file.toAbsolutePath().getParent();
        Path tmp = null;
        try {
            if (parent != null) {
                Files.createDirectories(parent);
            }
            StoreFile data = new StoreFile(FORMAT_VERSION, System.currentTimeMillis(),
                    store.exportCollabs(), store.exportHistory(),
                    store.exportDirs(), store.exportArchived(), store.exportTrashed());
            // 快照里可能有几千行 JSON：先落临时文件，避免读到写了一半的内容
            tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, mapper.writeValueAsString(data), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                // 某些文件系统（网络盘 / 老 Windows）不支持原子移动：退回普通替换
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            tmp = null;
            if (log.isDebugEnabled()) {
                log.debug("[FileCollab] 已落盘 {} 份协同文档: {}", store.size(), file);
            }
        } catch (Exception e) {
            // 关键：写失败要把脏标记放回去，否则这次改动要等到下一次写入才有机会落盘
            store.markDirty();
            log.error("[FileCollab] 落盘失败（已重新标脏，下一轮重试）: {} ({})", file, e.getMessage());
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // 临时文件残留无害：下次写入会覆盖它
                }
            }
        }
    }

    /**
     * 把损坏的落盘文件改名留档（{@code .corrupt-<时间戳>}），避免被下一轮落盘覆盖。
     */
    private void archiveBrokenFile() {
        try {
            Path broken = file.resolveSibling(file.getFileName() + ".corrupt-" + Instant.now().toEpochMilli());
            Files.move(file, broken, StandardCopyOption.REPLACE_EXISTING);
            log.warn("[FileCollab] 损坏文件已留档: {}", broken);
        } catch (IOException e) {
            log.warn("[FileCollab] 损坏文件留档失败（忽略）: {}", e.getMessage());
        }
    }

    /**
     * 备份根目录（供日志 / 运维核对）。
     *
     * @return 备份根目录
     */
    public Path getBackupRoot() {
        return backupRoot;
    }

    /**
     * 快照入队（保存主链路调用，必须非阻塞）。
     *
     * <p>队列有界：写盘落后于保存时宁可丢弃最晚这次备份，也不让编辑请求等磁盘。
     * 备份只影响「历史版本能否回退」，不影响当前内容本身。</p>
     *
     * @param id        协同文档号
     * @param version   快照版本
     * @param snapshot  快照内容
     * @param updatedAt 保存时间戳
     */
    @Override
    public void enqueue(String id, long version, String snapshot, long updatedAt) {
        if (!backupEnabled || id == null || id.isBlank() || snapshot == null || snapshot.isEmpty()
                || purgedIds.contains(id)) {
            return;
        }
        BackupTask task = new BackupTask(id, version, snapshot,
                updatedAt > 0L ? updatedAt : System.currentTimeMillis(), false);
        if (!backupQueue.offer(task)) {
            log.warn("[FileCollab] 备份队列已满，丢弃本次备份: id={} v={}", id, version);
        }
    }

    /**
     * 彻底删除文档时清掉它的备份目录。
     *
     * <p>删除任务排进同一条队列：先前入队的备份先写完、删除排在其后，顺序不会倒挂；
     * 同时把 id 记入已删除集合，删除之后迟到的备份任务直接丢弃。线程未启动
     * （备份未启用）时同步删除残留目录。</p>
     *
     * @param id 协同文档号
     */
    @Override
    public void delete(String id) {
        if (id == null || id.isBlank()) {
            return;
        }
        purgedIds.add(id);
        if (backupWorker == null) {
            deleteBackupDir(id);
            return;
        }
        try {
            backupQueue.put(new BackupTask(id, -1L, null, 0L, true));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            deleteBackupDir(id);
        }
    }

    /**
     * 按版本回读备份快照（历史列表淘汰后的回退来源）。
     *
     * @param id      协同文档号
     * @param version 版本号
     * @return 备份条目；不存在或读取失败返回 null
     */
    @Override
    public FileCollabStore.SnapshotEntry read(String id, long version) {
        if (id == null || id.isBlank() || purgedIds.contains(id)) {
            return null;
        }
        Path dir = backupRoot.resolve(shortSha(id, 16));
        BackupIndex index = readIndex(dir);
        if (index == null || index.entries() == null) {
            return null;
        }
        for (BackupEntry entry : index.entries()) {
            if (entry.version() != version) {
                continue;
            }
            Path snap = dir.resolve(shortSha(entry.sha(), 32) + ".snap");
            if (!Files.exists(snap)) {
                return null;
            }
            try {
                return new FileCollabStore.SnapshotEntry(version,
                        Files.readString(snap, StandardCharsets.UTF_8), entry.ts());
            } catch (IOException e) {
                log.warn("[FileCollab] 备份快照读取失败: {} ({})", snap, e.getMessage());
                return null;
            }
        }
        return null;
    }

    /**
     * 启动备份消费线程（幂等）。
     */
    private void startBackupWorker() {
        if (backupWorker != null) {
            return;
        }
        backupRunning = true;
        Thread worker = new Thread(this::drainBackupQueue, "file-collab-backup");
        worker.setDaemon(true);
        backupWorker = worker;
        worker.start();
        log.info("[FileCollab] 快照备份已启用: root={} queue={} keepRecent={} keepDays={}",
                backupRoot, backupQueue.size() + backupQueue.remainingCapacity(),
                BACKUP_KEEP_RECENT, BACKUP_KEEP_DAYS);
    }

    /**
     * 停止备份线程：先把已入队的快照尽量写完（最多 6 秒），再退出。
     */
    private void stopBackupWorker() {
        backupRunning = false;
        Thread worker = backupWorker;
        if (worker == null) {
            return;
        }
        backupWorker = null;
        worker.interrupt();
        try {
            worker.join(6000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 备份线程主循环：串行消费队列，失败只告警不重试。
     */
    private void drainBackupQueue() {
        while (backupRunning) {
            try {
                BackupTask task = backupQueue.poll(500L, TimeUnit.MILLISECONDS);
                if (task != null) {
                    writeBackup(task);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        // 关停窗口：把已入队的备份尽量写完，避免正常关闭时白丢最近几份版本
        long deadline = System.currentTimeMillis() + 5000L;
        BackupTask remain;
        while (System.currentTimeMillis() < deadline && (remain = backupQueue.poll()) != null) {
            writeBackup(remain);
        }
    }

    /**
     * 写一份内容寻址备份，并刷新索引、按保留策略清理旧文件。
     *
     * @param task 备份任务
     */
    private void writeBackup(BackupTask task) {
        if (task.remove()) {
            deleteBackupDir(task.id());
            return;
        }
        if (purgedIds.contains(task.id())) {
            return;
        }
        Path dir = backupRoot.resolve(shortSha(task.id(), 16));
        try {
            Files.createDirectories(dir);
            String sha = sha256Hex(task.snapshot());
            Path snap = dir.resolve(shortSha(sha, 32) + ".snap");
            if (!Files.exists(snap)) {
                writeAtomically(snap, task.snapshot());
            }
            Path indexFile = dir.resolve(BACKUP_INDEX_FILE);
            BackupIndex index = readIndex(dir);
            List<BackupEntry> entries = new ArrayList<>();
            if (index != null && index.entries() != null) {
                entries.addAll(index.entries());
            }
            long taskVersion = task.version();
            entries.removeIf(e -> e.version() == taskVersion);
            entries.add(new BackupEntry(task.version(), sha,
                    task.snapshot().getBytes(StandardCharsets.UTF_8).length, task.updatedAt()));
            entries = prune(entries);
            BackupIndex next = new BackupIndex(BACKUP_INDEX_VERSION, task.id(), entries);
            writeAtomically(indexFile, mapper.writeValueAsString(next));
            deleteUnreferencedSnapshots(dir, entries);
        } catch (Exception e) {
            log.warn("[FileCollab] 快照备份失败（忽略，不影响已保存内容）: id={} v={} ({})",
                    task.id(), task.version(), e.getMessage());
        }
    }

    /**
     * 读取备份索引（不存在或损坏返回 null）。
     *
     * @param dir 文档备份目录
     * @return 索引或 null
     */
    private BackupIndex readIndex(Path dir) {
        Path indexFile = dir.resolve(BACKUP_INDEX_FILE);
        if (!Files.exists(indexFile)) {
            return null;
        }
        try {
            return mapper.readValue(Files.readString(indexFile, StandardCharsets.UTF_8), BackupIndex.class);
        } catch (Exception e) {
            // 索引损坏：留档后按空索引重建，快照文件本身不删（本轮 private 清理见下）
            try {
                Files.move(indexFile, indexFile.resolveSibling(
                                BACKUP_INDEX_FILE + ".corrupt-" + Instant.now().toEpochMilli()),
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // 改名失败不影响本次备份写入
            }
            log.warn("[FileCollab] 备份索引解析失败，已留档并按新索引重建: {} ({})", indexFile, e.getMessage());
            return null;
        }
    }

    /**
     * 保留策略：最近 {@value #BACKUP_KEEP_RECENT} 个版本 ∪ 最近
     * {@value #BACKUP_KEEP_DAYS} 天每天最新一份。返回按版本号新→旧排序。
     *
     * @param entries 原始索引条目
     * @return 保留的条目
     */
    private static List<BackupEntry> prune(List<BackupEntry> entries) {
        List<BackupEntry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingLong(BackupEntry::version).reversed());
        if (sorted.size() <= BACKUP_KEEP_RECENT) {
            return sorted;
        }
        Set<Long> keep = new HashSet<>();
        for (int i = 0; i < BACKUP_KEEP_RECENT && i < sorted.size(); i++) {
            keep.add(sorted.get(i).version());
        }
        LocalDate cutoff = LocalDate.now().minusDays(BACKUP_KEEP_DAYS - 1L);
        Set<LocalDate> keptDays = new HashSet<>();
        List<BackupEntry> byTime = new ArrayList<>(sorted);
        byTime.sort(Comparator.comparingLong(BackupEntry::ts).reversed());
        for (BackupEntry entry : byTime) {
            LocalDate day = Instant.ofEpochMilli(entry.ts()).atZone(ZoneId.systemDefault()).toLocalDate();
            if (day.isBefore(cutoff)) {
                continue;
            }
            if (keptDays.add(day)) {
                keep.add(entry.version());
            }
        }
        List<BackupEntry> result = new ArrayList<>(keep.size());
        for (BackupEntry entry : sorted) {
            if (keep.contains(entry.version())) {
                result.add(entry);
            }
        }
        return result;
    }

    /**
     * 删除不再被索引引用的快照文件（同内容多版本共享一个文件，按 sha 判重）。
     *
     * @param dir     文档备份目录
     * @param entries 保留的索引条目
     */
    private static void deleteUnreferencedSnapshots(Path dir, List<BackupEntry> entries) {
        Set<String> keep = new HashSet<>();
        for (BackupEntry entry : entries) {
            if (entry.sha() != null && entry.sha().length() >= 32) {
                keep.add(entry.sha().substring(0, 32) + ".snap");
            }
        }
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.snap")) {
            for (Path snap : stream) {
                if (!keep.contains(snap.getFileName().toString())) {
                    Files.deleteIfExists(snap);
                }
            }
        } catch (IOException e) {
            log.debug("[FileCollab] 清理旧备份失败（忽略）: {} ({})", dir, e.getMessage());
        }
    }

    /**
     * 删除一个文档的备份目录（best-effort，目录不存在视为成功）。
     *
     * @param id 协同文档号
     */
    private void deleteBackupDir(String id) {
        Path dir = backupRoot.resolve(shortSha(id, 16));
        if (!Files.exists(dir)) {
            return;
        }
        try (java.util.stream.Stream<Path> walk = Files.walk(dir)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).toList();
            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
        } catch (IOException e) {
            log.warn("[FileCollab] 备份目录删除失败（忽略）: {} ({})", dir, e.getMessage());
        }
    }

    /**
     * 原子写文本文件（先写 {@code .tmp}，再替换）。
     *
     * @param target  目标文件
     * @param content 文本内容
     * @throws IOException 写盘失败
     */
    private static void writeAtomically(Path target, String content) throws IOException {
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicUnsupported) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /**
     * SHA-256 十六进制摘要。
     *
     * @param text 文本
     * @return 64 位小写十六进制
     */
    private static String sha256Hex(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM 不支持 SHA-256", e);
        }
    }

    /**
     * 取摘要前 N 位（用于目录 / 文件名，避免超长文件名与路径膨胀）。
     *
     * @param hex    摘要
     * @param length 需要的长度
     * @return 前缀
     */
    private static String shortSha(String hex, int length) {
        return hex.length() <= length ? hex : hex.substring(0, length);
    }

    /**
     * 备份任务。
     *
     * @param id        协同文档号
     * @param version   版本号（{@code remove=true} 时无意义）
     * @param snapshot  快照内容（{@code remove=true} 时为 null）
     * @param updatedAt 保存时间戳
     * @param remove    是否删除该文档的备份目录
     */
    private record BackupTask(String id, long version, String snapshot, long updatedAt, boolean remove) {
    }

    /**
     * 备份索引条目。
     *
     * @param version 版本号
     * @param sha     内容 SHA-256（完整 64 位十六进制）
     * @param size    快照字节数
     * @param ts      保存时间戳
     */
    public record BackupEntry(long version, String sha, long size, long ts) {
    }

    /**
     * 单个文档的备份索引（{@code index.json}）。
     *
     * @param version 索引格式版本
     * @param id      协同文档号
     * @param entries 备份条目（新→旧）
     */
    public record BackupIndex(int version, String id, List<BackupEntry> entries) {
    }

    /**
     * 落盘文件结构。
     *
     * <p>{@code dirs} / {@code archived} / {@code trashed} 是后加的字段：
     * 老版本文件里没有它们，Jackson 取到 null，装载侧按空处理，因此不需要迁移步骤。</p>
     *
     * @param format   格式版本
     * @param savedAt  落盘时间戳
     * @param collabs  全部协同文档
     * @param history  全部历史快照（id → 条目）
     * @param dirs     显式目录
     * @param archived 归档标记（id → 归档时间戳）
     * @param trashed  回收桶标记（id → 删除时间戳）
     */
    public record StoreFile(int format, long savedAt,
                            List<FileCollabStore.FileCollab> collabs,
                            Map<String, List<FileCollabStore.SnapshotEntry>> history,
                            List<String> dirs,
                            Map<String, Long> archived,
                            Map<String, Long> trashed) {
    }
}
