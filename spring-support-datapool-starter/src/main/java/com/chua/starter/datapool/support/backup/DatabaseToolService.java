package com.chua.starter.datapool.support.backup;

import com.chua.common.support.lang.cmd.CmdExecutors;
import com.chua.common.support.lang.cmd.CmdResult;
import com.chua.common.support.task.backup.DatabaseToolConfig;
import com.chua.common.support.task.backup.NativeCommandRunner;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 数据库客户端工具配置、检测与在线下载。
 *
 * <p>工具目录按数据库族保存到备份根目录下的 {@code backup-tools.properties}；
 * 下载任务异步执行，UI 通过状态接口轮询进度。只允许 https 与 portable 工具
 * （MySQL / PostgreSQL 的 zip 包），SQL Server / Oracle 需手工安装，H2/SQLite
 * 为文件型数据库不需要外部客户端。</p>
 *
 * @author CH
 * @since 2026/12/02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DatabaseToolService {

    /**
     * 支持的数据库族。
     */
    private static final List<String> PRODUCTS = List.of(
            "mysql", "postgresql", "sqlserver", "oracle", "h2", "sqlite");

    /**
     * 下载大小上限（2GB）。
     */
    private static final long MAX_DOWNLOAD_BYTES = 2L * 1024 * 1024 * 1024;

    /**
     * 产品显示名。
     */
    private static final Map<String, String> LABELS = Map.of(
            "mysql", "MySQL",
            "postgresql", "PostgreSQL",
            "sqlserver", "SQL Server",
            "oracle", "Oracle",
            "h2", "H2",
             "sqlite", "SQLite");

    /** 官方来源页面：仅用于页面展示与人工核对。 */
    private static final Map<String, String> OFFICIAL_PAGES = Map.of(
            "mysql", "https://dev.mysql.com/downloads/mysql/",
            "postgresql", "https://www.postgresql.org/download/windows/");

    /**
     * 后端确认过的官方压缩包直链。页面只提交产品名，避免把官网 HTML 页面误当成 zip 下载。
     * 版本更新时只需更新这里，界面不需要重新开放 URL 输入框。
     */
    private static final Map<String, String> OFFICIAL_DOWNLOADS = Map.of(
            "mysql", "https://dev.mysql.com/get/Downloads/MySQL-26.10/mysql-26.10.0.1-winx64.zip",
            "postgresql", "https://sbp.enterprisedb.com/getfile.jsp?fileid=1260821");

    /**
     * 备份服务（取备份根目录）。
     */
    private final DatabaseBackupService backupService;

    /**
     * 备份配置（工具目录属性兜底）。
     */
    private final DatabaseBackupProperties properties;

    /**
     * 下载执行器。
     */
    private final ExecutorService downloadExecutor = new java.util.concurrent.ThreadPoolExecutor(
            2, 2, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
            new java.util.concurrent.LinkedBlockingQueue<>(), runnable -> {
        Thread thread = new Thread(runnable, "db-tool-download");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 下载任务。
     */
    private final Map<String, DownloadTask> tasks = new ConcurrentHashMap<>();

    /**
     * HTTP 客户端。
     */
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /**
     * 列出每库工具配置与检测状态。
     *
     * @return 产品 → 视图
     */
    public List<ToolView> list() {
        Properties stored = load();
        List<ToolView> result = new ArrayList<>();
        for (String product : PRODUCTS) {
            result.add(toView(product, configOf(product, stored)));
        }
        return result;
    }

    /**
     * 保存工具配置。
     *
     * <p>{@code toolMode}（portable / installer / none）是<b>服务端按产品推导的能力位</b>，
     * 由 {@link #defaultMode(String)} 决定，不接受前端写入：一旦被写成空串或字面
     * {@code "null"}，能力矩阵会被永久破坏（下载按钮消失、portable 判断失效），
     * 而界面仍提示「已保存」。这里只持久化可编辑的 {@code binDir} / {@code version}，
     * 并删除历史遗留的手工下载地址，把下载来源收回服务端官方映射。</p>
     *
     * @param product 数据库族
     * @param config  配置
     * @return 保存后的视图（回读真实状态）
     */
    public ToolView save(String product, DatabaseToolConfig config) {
        requireProduct(product);
        DatabaseToolConfig target = config == null ? DatabaseToolConfig.builder().build() : config;
        Properties stored = load();
        put(stored, product, "binDir", target.getBinDir());
        stored.remove(product + ".downloadUrl");
        // 能力位只由服务端推导；顺手清掉历史遗留的非法值，避免继续被 configOf 读到
        put(stored, product, "toolMode", defaultMode(product));
        put(stored, product, "version", target.getVersion());
        store(stored);
        return toView(product, configOf(product, stored));
    }

    /**
     * 检测工具：定位可执行文件并读取版本。
     *
     * @param product 数据库族
     * @return 检测后的视图
     */
    public ToolView detect(String product) {
        requireProduct(product);
        Properties stored = load();
        DatabaseToolConfig config = configOf(product, stored);
        String exeName = executable(product);
        if (exeName == null) {
            return toView(product, config);
        }
        Path exe = NativeCommandRunner.locate(exeName, config);
        if (exe == null) {
            return toView(product, config);
        }
        String version = readVersion(product, exe);
        if (version != null && !version.isBlank()) {
            config.setVersion(version);
            put(stored, product, "version", version);
            store(stored);
        }
        return toView(product, config);
    }

    /**
     * 启动在线下载；只支持服务端登记的官方 https 直链与 portable 工具。
     *
     * @param product 数据库族
     * @return 任务 ID
     */
    public String download(String product) {
        requireProduct(product);
        if (!portable(product)) {
            throw new IllegalArgumentException(LABELS.getOrDefault(product, product)
                    + " 客户端需要手工安装，不能在线解压部署");
        }
        String url = OFFICIAL_DOWNLOADS.get(product);
        if (url == null || !url.startsWith("https://")) {
            throw new IllegalArgumentException(LABELS.getOrDefault(product, product)
                    + " 暂无已确认的官方压缩包直链，请打开官方来源页面手工安装");
        }
        DownloadTask task = new DownloadTask(UUID.randomUUID().toString().replace("-", ""), product, url);
        tasks.put(task.id, task);
        downloadExecutor.submit(() -> runDownload(task));
        return task.id;
    }

    /**
     * 查询下载状态。
     *
     * @param id 任务 ID
     * @return 状态
     */
    public DownloadStatus status(String id) {
        DownloadTask task = tasks.get(id);
        if (task == null) {
            throw new IllegalArgumentException("下载任务不存在: " + id);
        }
        return task.view();
    }

    /**
     * 关闭下载线程池。
     */
    @PreDestroy
    public void shutdown() {
        downloadExecutor.shutdownNow();
    }

    /**
     * 执行下载。
     *
     * @param task 任务
     */
    private void runDownload(DownloadTask task) {
        Path toolsRoot = backupService.backupRoot().resolve("tools");
        Path temp = null;
        try {
            Files.createDirectories(toolsRoot);
            temp = Files.createTempFile(toolsRoot, task.product + "-", ".download");
            HttpRequest request = HttpRequest.newBuilder(URI.create(task.url))
                    .timeout(Duration.ofMinutes(30))
                    .header("User-Agent", "magpie-db-tool/1.0")
                    .GET()
                    .build();
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                throw new IOException("下载失败: HTTP " + response.statusCode());
            }
            task.total = response.headers().firstValueAsLong("content-length").orElse(-1L);
            try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(temp)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                long count = 0;
                while ((read = in.read(buffer)) >= 0) {
                    out.write(buffer, 0, read);
                    count += read;
                    if (count > MAX_DOWNLOAD_BYTES) {
                        throw new IOException("下载超过 2GB 上限");
                    }
                    task.done = count;
                }
            }
            Path productDir = toolsRoot.resolve(task.product);
            Files.createDirectories(productDir);
            String fileName = fileName(task.url);
            if (fileName.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                Path extract = productDir.resolve("pkg-" + task.id);
                unzip(temp, extract);
                Path executable = findExecutable(extract, task.product);
                if (executable == null) {
                    throw new IOException("压缩包内未找到 " + executableName(task.product));
                }
                task.binDir = executable.getParent().toString();
            } else {
                Path destination = productDir.resolve(fileName.isBlank() ? "tool.bin" : fileName);
                Files.move(temp, destination, StandardCopyOption.REPLACE_EXISTING);
                temp = null;
                if (fileName.toLowerCase(Locale.ROOT).endsWith(".exe")) {
                    task.binDir = destination.getParent().toString();
                }
            }
            DatabaseToolConfig config = configOf(task.product, load());
            config.setBinDir(task.binDir);
            config.setDownloadUrl(task.url);
            config.setToolMode("portable");
            save(task.product, config);
            task.state = "SUCCESS";
            task.message = "下载完成";
        } catch (Exception e) {
            task.state = "FAILURE";
            task.message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.warn("[database-backup] 工具下载失败 {}: {}", task.url, task.message);
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // 临时文件清理失败不影响任务结果
                }
            }
        }
    }

    /**
     * 读取当前产品的配置（properties 兜底 + 文件覆盖）。
     *
     * @param product 产品
     * @param stored  文件配置
     * @return 配置
     */
    private DatabaseToolConfig configOf(String product, Properties stored) {
        String binDir = firstNonBlank(stored.getProperty(product + ".binDir"),
                properties.getToolDirs() == null ? null : properties.getToolDirs().get(product));
        return DatabaseToolConfig.builder()
                .binDir(binDir)
                .downloadUrl(null)
                .toolMode(normalizeToolMode(product, stored.getProperty(product + ".toolMode")))
                .version(stored.getProperty(product + ".version"))
                .build();
    }

    /**
     * 归一化 {@code toolMode}：只认 portable / installer / none。
     *
     * <p>历史库里可能残留空串、{@code "null"}（字符串化空值）或其它非法值，一律回退
     * 到服务端推导值 {@link #defaultMode(String)}，保证能力矩阵（{@code downloadable}）
     * 不会因为一份脏配置而失效。</p>
     *
     * @param product 产品
     * @param stored  文件中的原始值
     * @return 合法的工具形态
     */
    private String normalizeToolMode(String product, String stored) {
        if ("portable".equals(stored) || "installer".equals(stored) || "none".equals(stored)) {
            return stored;
        }
        return defaultMode(product);
    }

    /**
     * 转成视图。
     *
     * @param product 产品
     * @param config  配置
     * @return 视图
     */
    private ToolView toView(String product, DatabaseToolConfig config) {
        String exeName = executable(product);
        Path exe = exeName == null ? null : NativeCommandRunner.locate(exeName, config);
        boolean available = exe != null || "h2".equals(product) || "sqlite".equals(product);
        String note;
        if ("h2".equals(product) || "sqlite".equals(product)) {
            note = "文件型数据库，无需外部客户端工具";
        } else if (!portable(product)) {
            note = "需手工安装客户端；未安装时使用 JDBC 兜底";
        } else if (exe == null) {
            note = "未检测到客户端，使用 PATH 或配置目录；未安装时走 JDBC 兜底";
        } else {
            note = "已检测到客户端";
        }
        String officialUrl = OFFICIAL_PAGES.getOrDefault(product, "");
        return new ToolView(product, LABELS.getOrDefault(product, product), config.getBinDir(),
                portable(product) ? officialUrl : null, config.getToolMode(), config.getVersion(), available,
                exe == null ? null : exe.toString(), note, portable(product));
    }

    /**
     * 读取当前产品的可执行文件名。
     *
     * @param product 产品
     * @return 名称；文件型数据库返回 null
     */
    private String executable(String product) {
        return switch (product) {
            case "mysql" -> "mysqldump";
            case "postgresql" -> "pg_dump";
            case "sqlserver" -> "sqlcmd";
            case "oracle" -> "expdp";
            default -> null;
        };
    }

    /**
     * 可执行文件名（用于下载后查找）。
     *
     * @param product 产品
     * @return 名称
     */
    private String executableName(String product) {
        String name = executable(product);
        return name == null ? "" : name;
    }

    /**
     * 默认模式。
     *
     * @param product 产品
     * @return portable / installer / none
     */
    private String defaultMode(String product) {
        return switch (product) {
            case "mysql", "postgresql" -> "portable";
            case "sqlserver", "oracle" -> "installer";
            default -> "none";
        };
    }

    /**
     * 是否支持在线下载（portable）。
     *
     * @param product 产品
     * @return true
     */
    private boolean portable(String product) {
        return "mysql".equals(product) || "postgresql".equals(product);
    }

    /**
     * 读版本：--version / -?（SQL Server）。
     *
     * @param product 产品
     * @param exe     可执行文件
     * @return 版本文本
     */
    private String readVersion(String product, Path exe) {
        String option = switch (product) {
            case "sqlserver" -> "-?";
            case "oracle" -> "help=y";
            default -> "--version";
        };
        try {
            CmdResult result = CmdExecutors.getExecutor().execute(
                    new String[]{exe.toString(), option}, 15, TimeUnit.SECONDS);
            String stdout = result.getStdout();
            if (stdout == null || stdout.isBlank()) {
                return null;
            }
            for (String line : stdout.split("\\R")) {
                if (!line.isBlank()) {
                    return line.trim();
                }
            }
        } catch (Exception e) {
            log.debug("[database-backup] 读取工具版本失败 {}: {}", exe, e.getMessage());
        }
        return null;
    }

    /**
     * 解压 zip，拒绝路径越界。
     *
     * @param zip    zip 文件
     * @param target 目标目录
     * @throws IOException 解压失败
     */
    private void unzip(Path zip, Path target) throws IOException {
        Path root = target.toAbsolutePath().normalize();
        Files.createDirectories(root);
        try (ZipInputStream input = new ZipInputStream(Files.newInputStream(zip))) {
            ZipEntry entry;
            while ((entry = input.getNextEntry()) != null) {
                Path out = root.resolve(entry.getName()).normalize();
                if (!out.startsWith(root)) {
                    throw new IOException("压缩包包含越界路径: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(out);
                    continue;
                }
                Files.createDirectories(out.getParent());
                Files.copy(input, out, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /**
     * 在目录内查找可执行文件。
     *
     * @param root    根目录
     * @param product 产品
     * @return 可执行文件；未找到 null
     * @throws IOException 遍历失败
     */
    private Path findExecutable(Path root, String product) throws IOException {
        String name = executableName(product);
        if (name.isBlank()) {
            return null;
        }
        try (var stream = Files.walk(root, 6)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> {
                        String file = path.getFileName().toString().toLowerCase(Locale.ROOT);
                        String target = name.toLowerCase(Locale.ROOT);
                        return file.equals(target) || file.equals(target + ".exe");
                    })
                    .findFirst()
                    .orElse(null);
        }
    }

    /**
     * URL 文件名。
     *
     * @param url 地址
     * @return 文件名
     */
    private String fileName(String url) {
        try {
            String path = URI.create(url).getPath();
            int slash = path.lastIndexOf('/');
            return slash >= 0 ? path.substring(slash + 1) : path;
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 读取 properties 文件。
     *
     * @return 配置
     */
    private Properties load() {
        Properties properties = new Properties();
        Path file = configFile();
        if (file != null && Files.isRegularFile(file)) {
            try (InputStream input = Files.newInputStream(file)) {
                properties.load(input);
            } catch (IOException e) {
                log.warn("[database-backup] 读取工具配置失败: {}", e.getMessage());
            }
        }
        return properties;
    }

    /**
     * 写 properties 文件。
     *
     * @param properties 配置
     */
    private void store(Properties properties) {
        Path file = configFile();
        if (file == null) {
            return;
        }
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream output = Files.newOutputStream(file)) {
                properties.store(output, "database backup tools");
            }
        } catch (IOException e) {
            throw new IllegalStateException("保存工具配置失败: " + e.getMessage(), e);
        }
    }

    /**
     * 工具配置文件。
     *
     * @return 路径
     */
    private Path configFile() {
        try {
            return backupService.backupRoot().resolve("backup-tools.properties");
        } catch (Exception e) {
            log.warn("[database-backup] 备份根目录不可用，工具配置不落盘: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 写入一个键，空值删除。
     *
     * @param properties 配置
     * @param product    产品
     * @param key        键
     * @param value      值
     */
    private void put(Properties properties, String product, String key, String value) {
        if (value == null || value.isBlank()) {
            properties.remove(product + "." + key);
        } else {
            properties.setProperty(product + "." + key, value.trim());
        }
    }

    /**
     * 校验产品名。
     *
     * @param product 产品
     */
    private void requireProduct(String product) {
        if (product == null || !PRODUCTS.contains(product.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("不支持的数据库产品: " + product);
        }
    }

    /**
     * 取第一个非空值。
     *
     * @param first  首选
     * @param second 兜底
     * @return 非空值
     */
    private String firstNonBlank(String first, String second) {
        return first != null && !first.isBlank() ? first : second;
    }

    /**
     * 工具视图。
     *
     * @param product     产品
     * @param label       显示名
     * @param binDir      bin 目录
     * @param officialUrl 官方来源页面
     * @param toolMode    portable / installer / none
     * @param version     版本
     * @param available   是否已检测到
     * @param executable  可执行文件路径
     * @param note        说明
     * @param downloadable 是否支持在线下载
     */
    public record ToolView(String product, String label, String binDir, String officialUrl,
                           String toolMode, String version, boolean available,
                           String executable, String note, boolean downloadable) {
    }

    /**
     * 下载状态。
     *
     * @param id              任务 ID
     * @param product         产品
     * @param url             下载地址
     * @param state           RUNNING / SUCCESS / FAILURE
     * @param totalBytes      总字节（未知 -1）
     * @param downloadedBytes 已下载字节
     * @param message         结果说明
     * @param binDir          下载后的 bin 目录
     */
    public record DownloadStatus(String id, String product, String url, String state,
                                 long totalBytes, long downloadedBytes, String message, String binDir) {
    }

    /**
     * 下载任务内部状态。
     */
    private static final class DownloadTask {
        private final String id;
        private final String product;
        private final String url;
        private volatile String state = "RUNNING";
        private volatile long total = -1;
        private volatile long done = 0;
        private volatile String message = "正在下载";
        private volatile String binDir = "";

        private DownloadTask(String id, String product, String url) {
            this.id = id;
            this.product = product;
            this.url = url;
        }

        private DownloadStatus view() {
            return new DownloadStatus(id, product, url, state, total, done, message, binDir);
        }
    }
}
