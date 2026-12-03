package com.chua.starter.datapool.support.backup;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * 备份队列调度配置。
 *
 * <p>队列有两种取任务策略：</p>
 * <ul>
 *   <li>{@code IMMEDIATE}（默认）：上一个任务结束后立刻取下一个，队列串行消化；</li>
 *   <li>{@code INTERVAL}：上一个任务结束后固定等待 {@code intervalSeconds} 秒再取下一个，
 *       用于错开数据库高峰。</li>
 * </ul>
 *
 * <p>配置属于运维运行期参数，跟着备份产物一起落在备份根目录的
 * {@code backup-queue.properties}（与 {@code backup-tools.properties} 同口径），
 * 页面刷新/服务重启后保持；不读启动参数，避免出现「页面改了、重启又回去」的两套口径。</p>
 *
 * @author CH
 * @since 2026/12/03
 */
@Slf4j
@Component
public class BackupQueueSettings {

    /** 串行立即执行：上一个完成即取下一个 */
    public static final String MODE_IMMEDIATE = "IMMEDIATE";

    /** 固定间隔：上一个完成后等待 N 秒再取下一个 */
    public static final String MODE_INTERVAL = "INTERVAL";

    /** 间隔上限（秒）：防止误填把队列停成「永不执行」 */
    private static final int MAX_INTERVAL_SECONDS = 24 * 60 * 60;

    private static final String KEY_MODE = "queue.mode";
    private static final String KEY_INTERVAL = "queue.interval-seconds";

    private final DatabaseBackupService backupService;

    public BackupQueueSettings(DatabaseBackupService backupService) {
        this.backupService = backupService;
    }

    /**
     * 队列调度视图。
     *
     * @param mode            调度策略：IMMEDIATE / INTERVAL
     * @param intervalSeconds 固定间隔秒数（IMMEDIATE 时为 0）
     */
    public record View(String mode, int intervalSeconds) {
    }

    /**
     * 读取当前调度配置；配置文件缺失或损坏时回落默认（立即执行）。
     *
     * @return 调度视图
     */
    public View view() {
        Properties properties = load();
        String mode = MODE_INTERVAL.equalsIgnoreCase(properties.getProperty(KEY_MODE, ""))
                ? MODE_INTERVAL : MODE_IMMEDIATE;
        int interval = parseInt(properties.getProperty(KEY_INTERVAL), 0);
        if (mode == MODE_INTERVAL && interval <= 0) {
            mode = MODE_IMMEDIATE;
        }
        return new View(mode, mode == MODE_IMMEDIATE ? 0 : interval);
    }

    /**
     * 保存调度配置并返回落盘后的真实值（非法入参归一后再返回，页面按回读结果渲染）。
     *
     * @param mode            调度策略：IMMEDIATE / INTERVAL，其它值回落 IMMEDIATE
     * @param intervalSeconds 固定间隔秒数，INTERVAL 下至少 1 秒，封顶 24 小时
     * @return 落盘后的调度视图
     */
    public View save(String mode, Integer intervalSeconds) {
        String normalized = MODE_INTERVAL.equalsIgnoreCase(mode) ? MODE_INTERVAL : MODE_IMMEDIATE;
        int interval = intervalSeconds == null ? 0 : intervalSeconds;
        if (interval <= 0) {
            normalized = MODE_IMMEDIATE;
        }
        if (interval > MAX_INTERVAL_SECONDS) {
            interval = MAX_INTERVAL_SECONDS;
        }
        Properties properties = load();
        properties.setProperty(KEY_MODE, normalized);
        properties.setProperty(KEY_INTERVAL, String.valueOf(normalized == MODE_INTERVAL ? interval : 0));
        store(properties);
        log.info("[backup-queue] 调度配置已更新: mode={} intervalSeconds={}", normalized,
                normalized == MODE_INTERVAL ? interval : 0);
        return view();
    }

    /**
     * 当前固定间隔秒数；0 表示立即执行下一个。
     *
     * @return 间隔秒数
     */
    public int intervalSeconds() {
        return view().intervalSeconds();
    }

    /**
     * 读配置文件。
     *
     * @return 属性（失败时返回空属性）
     */
    private Properties load() {
        Properties properties = new Properties();
        Path file = configFile();
        if (file != null && Files.isRegularFile(file)) {
            try (InputStream input = Files.newInputStream(file)) {
                properties.load(input);
            } catch (IOException e) {
                log.warn("[backup-queue] 读取队列配置失败: {}", e.getMessage());
            }
        }
        return properties;
    }

    /**
     * 写配置文件。
     *
     * @param properties 属性
     */
    private void store(Properties properties) {
        Path file = configFile();
        if (file == null) {
            throw new IllegalStateException("备份根目录不可用，队列配置无法落盘");
        }
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream output = Files.newOutputStream(file)) {
                properties.store(output, "database backup queue");
            }
        } catch (IOException e) {
            throw new IllegalStateException("保存队列配置失败: " + e.getMessage(), e);
        }
    }

    /**
     * 队列配置文件位置（备份根目录下，与产物同生命周期）。
     *
     * @return 路径，根目录不可用时为 null
     */
    private Path configFile() {
        try {
            return backupService.backupRoot().resolve("backup-queue.properties");
        } catch (Exception e) {
            log.warn("[backup-queue] 备份根目录不可用，队列配置不落盘: {}", e.getMessage());
            return null;
        }
    }

    private static int parseInt(String value, int fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
