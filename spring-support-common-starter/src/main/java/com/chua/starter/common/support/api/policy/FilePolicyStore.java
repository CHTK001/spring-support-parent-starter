package com.chua.starter.common.support.api.policy;

import com.chua.common.support.lang.datasource.engine.Engine;
import com.chua.datasource.support.engine.FileEngine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 文件模式策略存储（默认实现）。
 *
 * <p>经 utils 的 {@code Engine} SPI 取 {@code file} 引擎实例，表名 {@code policy}，
 * 底层文件为 CSV（首行表头）。初始化时若文件不存在则写表头建空表，再 {@code load}；
 * 写入走 {@code executeSql} 的 INSERT/UPDATE/DELETE 并同步落盘，重启后 {@code load} 读回。
 * 策略行数量级很小，故不开启分段存储，走 FileEngine 的内存表 + 同步回写路径。</p>
 *
 * <p>CSV 文件系统实现由宿主装配提供（utils filesystem）；未装配时 {@code load} 抛可读异常，
 * 策略中心据此整体降级为「仅内存 + YAML」，不拖垮宿主启动。</p>
 */
@Slf4j
public class FilePolicyStore implements PolicyStore {

    /**
     * 策略逻辑表名（FileEngine 加载名）。
     */
    public static final String TABLE = "policy";

    /**
     * 种子/落盘 CSV 表头（与 {@link PolicyRow} 字段一一对应）。
     */
    static final String HEADER = "module,configKey,configValue,valueType,description,enabled,updatedAt";

    /**
     * 引擎实例（SPI 新建，非缓存单例，避免与其它模块共用同一 load 状态）。
     */
    private final Engine engine;

    /**
     * 是否可用（文件不存在且建目失败时置 false，读写走空实现并告警）。
     */
    private final boolean available;

    /**
     * 策略 CSV 文件路径（变更感知轮询用；不可用时为 null）。
     */
    private final Path filePath;

    /**
     * 上次观察到的文件修改时刻（毫秒；-1 表示尚未观察）。
     */
    private volatile long lastModifiedMillis = -1L;

    /**
     * 上次观察到的文件大小（字节；与 mtime 一起判手工改动）。
     */
    private volatile long lastSize = -1L;

    /**
     * 构造：按路径建表并加载。
     *
     * @param file 策略 CSV 文件路径
     */
    public FilePolicyStore(Path file) {
        Engine created = null;
        boolean ok = false;
        try {
            created = newFileEngine();
            if (created instanceof FileEngine fileEngine) {
                ensureSeedFile(file);
                fileEngine.syncOnWrite(true).load(TABLE, file.toString(), "csv");
                ok = true;
            } else {
                log.warn("[policy] file 引擎 SPI 返回非 FileEngine 实例，策略文件存储不可用: {}",
                        created == null ? "null" : created.getClass().getName());
            }
        } catch (IOException | RuntimeException e) {
            log.warn("[policy] 策略文件存储初始化失败（策略中心将仅内存+配置生效）: {}", e.getMessage());
        }
        this.engine = created;
        this.available = ok;
        this.filePath = ok ? file.toAbsolutePath() : null;
        if (ok) {
            refreshStamp();
        }
    }

    /**
     * 刷新文件时间戳快照（构造后与每次本类写入后调用）。
     */
    private void refreshStamp() {
        if (filePath == null) {
            return;
        }
        try {
            lastModifiedMillis = Files.getLastModifiedTime(filePath).toMillis();
            lastSize = Files.size(filePath);
        } catch (IOException ignored) {
            // 文件刚被删等竞态：保持旧快照，下轮轮询再判
        }
    }

    /**
     * 文件是否被外部改过（mtime 或大小与上次快照不一致）。
     *
     * <p>本类自己的写入会先刷新快照，不会误报；手工改文件（编辑器保存）
     * 必改 mtime（大小可能不变），故两项一起判。</p>
     *
     * @return true 表示检测到外部变更
     */
    public boolean externallyChanged() {
        if (!available || filePath == null) {
            return false;
        }
        try {
            long mtime = Files.getLastModifiedTime(filePath).toMillis();
            long size = Files.size(filePath);
            return mtime != lastModifiedMillis || size != lastSize;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * 重新加载文件到引擎并刷新快照（外部变更后调用）。
     *
     * @return true 表示重载成功
     */
    public synchronized boolean reload() {
        if (!available || !(engine instanceof FileEngine)) {
            return false;
        }
        try {
            ((FileEngine) engine).load(TABLE, filePath.toString(), "csv");
            refreshStamp();
            return true;
        } catch (RuntimeException e) {
            log.warn("[policy] 策略文件重载失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 经 SPI 新建一个 file 引擎（门户入口，不走缓存单例）。
     *
     * @return 引擎实例，未注册返回 null
     */
    private static Engine newFileEngine() {
        // getNewExtension 每次新建实例：SPI 缓存的 create("file") 是单例，
        // 多个 FilePolicyStore 共用会互相覆盖 load 状态（测试与多宿主同进程时尤甚）。
        try {
            return com.chua.common.support.spi.ServiceProvider.of(Engine.class).getNewExtension("file");
        } catch (RuntimeException e) {
            return Engine.create("file");
        }
    }

    /**
     * 确保种子文件存在：不存在则建父目录并写入表头。
     *
     * @param file 策略文件
     * @throws IOException 建文件失败
     */
    private static void ensureSeedFile(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (!Files.exists(file)) {
            Files.writeString(file, HEADER + "\n", StandardCharsets.UTF_8);
            log.info("[policy] 已创建策略文件: {}", file.toAbsolutePath());
        }
    }

    /**
     * 是否可用（文件存储已成功加载）。

     * @return true 表示读写落盘
     */
    public boolean available() {
        return available;
    }

    @Override
    public Map<String, String> getModuleConfig(String module) {
        Map<String, String> result = new LinkedHashMap<>();
        if (!available) {
            return result;
        }
        for (PolicyRow row : listAll()) {
            if (module.equals(row.getModule()) && StringUtils.hasText(row.getConfigValue())) {
                result.put(row.getConfigKey(), row.getConfigValue());
            }
        }
        return result;
    }

    @Override
    public List<PolicyRow> listAll() {
        List<PolicyRow> result = new ArrayList<>();
        if (!available) {
            return result;
        }
        try {
            List<Map<String, Object>> rows = engine.querySql("select * from " + TABLE + " order by module, configKey");
            for (Map<String, Object> row : rows) {
                result.add(toRow(row));
            }
        } catch (RuntimeException e) {
            log.warn("[policy] 策略行读取失败: {}", e.getMessage());
        }
        return result;
    }

    @Override
    public String get(String module, String configKey) {
        return getModuleConfig(module).get(configKey);
    }

    @Override
    public int put(String module, String configKey, String configValue, String valueType, String description) {
        if (!available) {
            log.warn("[policy] 策略文件存储不可用，写入仅内存生效（重启丢失）: {}.{}", module, configKey);
            return 0;
        }
        String now = now();
        boolean exists = listAll().stream()
                .anyMatch(row -> module.equals(row.getModule()) && configKey.equals(row.getConfigKey()));
        try {
            int affected;
            if (!exists) {
                affected = engine.executeSql("insert into " + TABLE
                                + "(module, configKey, configValue, valueType, description, enabled, updatedAt)"
                                + " values(?, ?, ?, ?, ?, ?, ?)",
                        module, configKey, configValue == null ? "" : configValue,
                        valueType == null ? "string" : valueType,
                        description == null ? "" : description, "true", now);
            } else {
                affected = engine.executeSql("update " + TABLE
                                + " set configValue = ?, valueType = ?, description = ?, updatedAt = ?"
                                + " where module = ? and configKey = ?",
                        configValue == null ? "" : configValue,
                        valueType == null ? "string" : valueType,
                        description == null ? "" : description, now, module, configKey);
            }
            refreshStamp();
            return affected;
        } catch (RuntimeException e) {
            log.warn("[policy] 策略写入失败: {}.{} - {}", module, configKey, e.getMessage());
            return 0;
        }
    }

    @Override
    public int delete(String module, String configKey) {
        if (!available) {
            return 0;
        }
        try {
            int affected = engine.executeSql("delete from " + TABLE + " where module = ? and configKey = ?",
                    module, configKey);
            refreshStamp();
            return affected;
        } catch (RuntimeException e) {
            log.warn("[policy] 策略删除失败: {}.{} - {}", module, configKey, e.getMessage());
            return 0;
        }
    }

    @Override
    public int replaceModule(String module, Map<String, String> config) {
        deleteModuleRows(module);
        int written = 0;
        for (Map.Entry<String, String> entry : config.entrySet()) {
            written += put(module, entry.getKey(), entry.getValue(), inferType(entry.getValue()), "");
        }
        return written;
    }

    /**
     * 删除模块全部行（整模块替换前清理）。
     *
     * @param module 模块键
     */
    private void deleteModuleRows(String module) {
        if (!available) {
            return;
        }
        try {
            engine.executeSql("delete from " + TABLE + " where module = ?", module);
        } catch (RuntimeException e) {
            log.warn("[policy] 整模块替换清行失败: {} - {}", module, e.getMessage());
        }
    }

    /**
     * 行映射：CSV 列值统一转文本。
     *
     * @param row SQL 行
     * @return 策略行
     */
    private static PolicyRow toRow(Map<String, Object> row) {
        PolicyRow entity = new PolicyRow();
        entity.setModule(text(row.get("module")));
        entity.setConfigKey(text(row.get("configKey")));
        entity.setConfigValue(text(row.get("configValue")));
        entity.setValueType(text(row.get("valueType")));
        entity.setDescription(text(row.get("description")));
        entity.setEnabled(text(row.get("enabled")));
        entity.setUpdatedAt(text(row.get("updatedAt")));
        return entity;
    }

    /**
     * 值转文本（null 保持 null，数字/布尔转其标准文本）。
     *
     * @param value 原值
     * @return 文本
     */
    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 按值形态推断类型提示（仅供前端表单渲染）。
     *
     * @param value 值文本
     * @return boolean / number / string
     */
    static String inferType(String value) {
        if (value == null) {
            return "string";
        }
        String trimmed = value.trim();
        if ("true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed)) {
            return "boolean";
        }
        try {
            Double.parseDouble(trimmed);
            return "number";
        } catch (NumberFormatException e) {
            return "string";
        }
    }

    /**
     * 当前时间文本（yyyy-MM-dd HH:mm:ss）。
     *
     * @return 时间文本
     */
    private static String now() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }
}
