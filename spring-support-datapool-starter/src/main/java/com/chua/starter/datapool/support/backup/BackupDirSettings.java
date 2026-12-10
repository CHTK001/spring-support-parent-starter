package com.chua.starter.datapool.support.backup;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/**
 * 备份根目录的运行期配置。
 *
 * <p>备份根目录原来只读启动参数 {@code plugin.monitor.database-backup.backup-dir}，
 * 换目录必须改启动配置并重启服务。这里补一份运行期覆盖：页面选择目录后落盘，
 * 下次启动仍生效，且不覆盖启动参数的语义——清空覆盖即回落到启动参数/默认目录。</p>
 *
 * <p><b>为什么配置文件不放在备份根目录</b>：根目录本身会被覆盖项改变，
 * 把「根目录配置」写在新根目录里会随切换丢失（换成新目录后找不到旧配置）。
 * 因此固定落在 {@code {user.home}/monitor-backup/backup-settings.properties}，
 * 与默认根目录同一父目录、不随选择变化。</p>
 *
 * @author CH
 * @since 2026/12/10
 */
@Slf4j
@Component
public class BackupDirSettings {

    /** 覆盖项键名 */
    private static final String KEY_DIR = "backup.dir";

    /** 配置目录名（位于用户主目录下，与默认备份根同父） */
    private static final String CONFIG_DIR = "monitor-backup";

    /** 配置文件名 */
    private static final String CONFIG_FILE = "backup-settings.properties";

    private final DatabaseBackupProperties properties;

    public BackupDirSettings(DatabaseBackupProperties properties) {
        this.properties = properties;
    }

    /**
     * 备份目录视图。
     *
     * @param backupDir       当前生效目录（绝对路径）
     * @param defaultBackupDir 未覆盖时使用的目录（启动参数或默认目录）
     * @param overridden      是否被页面覆盖
     */
    public record View(String backupDir, String defaultBackupDir, boolean overridden) {
    }

    /**
     * 启动参数/默认规则得到的目录（不含页面覆盖）。
     *
     * @return 默认目录绝对路径
     */
    public String defaultDir() {
        String configured = properties.getBackupDir();
        Path dir = (configured == null || configured.isBlank())
                ? Paths.get(System.getProperty("user.home"), CONFIG_DIR, "database")
                : Paths.get(configured);
        return dir.toAbsolutePath().normalize().toString();
    }

    /**
     * 页面覆盖的目录；未覆盖时为 {@code null}。
     *
     * @return 覆盖目录或 null
     */
    public String overrideDir() {
        String value = load().getProperty(KEY_DIR);
        return value == null || value.isBlank() ? null : value.trim();
    }

    /**
     * 当前实际生效的备份目录（覆盖优先）。
     *
     * @return 生效目录绝对路径
     */
    public String effectiveDir() {
        String override = overrideDir();
        return override == null ? defaultDir() : override;
    }

    /**
     * 当前配置视图。
     *
     * @return 视图
     */
    public View view() {
        String override = overrideDir();
        return new View(override == null ? defaultDir() : override, defaultDir(), override != null);
    }

    /**
     * 保存覆盖目录并返回落盘后的真实视图。
     *
     * <p>入参为空白表示清除覆盖、回落到启动参数/默认目录。目录不存在会被创建；
     * 已存在但不是目录、不可写、不是绝对路径都直接拒绝（避免备份跑起来才发现写不进去）。</p>
     *
     * @param rawPath 目标绝对路径（空白 = 清除覆盖）
     * @return 落盘后的视图
     */
    public View save(String rawPath) {
        String path = rawPath == null ? "" : rawPath.trim();
        Properties store = load();
        if (path.isEmpty()) {
            store.remove(KEY_DIR);
            persist(store);
            log.info("[database-backup] 备份目录覆盖已清除，回落到 {}", defaultDir());
            return view();
        }
        Path dir = Paths.get(path);
        if (!dir.isAbsolute()) {
            throw new IllegalArgumentException("备份目录必须是绝对路径: " + path);
        }
        dir = dir.normalize();
        try {
            if (Files.exists(dir) && !Files.isDirectory(dir)) {
                throw new IllegalArgumentException("目标已存在且不是目录: " + dir);
            }
            Files.createDirectories(dir);
            if (!Files.isWritable(dir)) {
                throw new IllegalArgumentException("目录不可写: " + dir);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("备份目录不可用: " + dir + "（" + e.getMessage() + "）");
        }
        store.setProperty(KEY_DIR, dir.toString());
        persist(store);
        log.info("[database-backup] 备份目录已切换为 {}", dir);
        return view();
    }

    /**
     * 读配置文件。
     *
     * @return 属性（读取失败返回空属性，回落默认目录）
     */
    private Properties load() {
        Properties properties = new Properties();
        Path file = configFile();
        if (Files.isRegularFile(file)) {
            try (InputStream input = Files.newInputStream(file)) {
                properties.load(input);
            } catch (IOException e) {
                log.warn("[database-backup] 读取备份目录配置失败: {}", e.getMessage());
            }
        }
        return properties;
    }

    /**
     * 写配置文件。
     *
     * @param properties 属性
     */
    private void persist(Properties properties) {
        Path file = configFile();
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream output = Files.newOutputStream(file)) {
                properties.store(output, "database backup dir");
            }
        } catch (IOException e) {
            throw new IllegalStateException("保存备份目录配置失败: " + e.getMessage(), e);
        }
    }

    /**
     * 配置文件位置：固定在用户主目录，不随备份根目录变化。
     *
     * @return 配置路径
     */
    private Path configFile() {
        return Paths.get(System.getProperty("user.home"), CONFIG_DIR, CONFIG_FILE).toAbsolutePath().normalize();
    }
}
