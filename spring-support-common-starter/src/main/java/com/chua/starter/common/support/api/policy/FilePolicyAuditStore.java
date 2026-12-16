package com.chua.starter.common.support.api.policy;

import com.chua.common.support.lang.datasource.engine.Engine;
import com.chua.datasource.support.engine.FileEngine;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 文件模式审计存储：与策略文件同目录、独立 CSV，重启后可查。
 *
 * <p>表名 {@code policy_audit}，列与 {@link PolicyAuditEntry} 字段一一对应
 * （值摘要已掩码）。追加即 INSERT 并同步落盘；读取按 {@code at} 倒序取尾部。
 * 超过 {@link #MAX_ROWS} 行时删除最旧的 {@link #PRUNE_ROWS} 行，
 * 避免审计文件无限膨胀。</p>
 *
 * <p>初始化失败（无 CSV 文件系统实现 / 目录不可写）时 {@link #available()} 为 false，
 * 策略中心自动回落内存环形，不影响保存链路。</p>
 */
@Slf4j
public class FilePolicyAuditStore implements PolicyAuditStore {

    /**
     * 审计逻辑表名。
     */
    public static final String TABLE = "policy_audit";

    /**
     * CSV 表头。
     */
    static final String HEADER = "module,configKey,action,valueSummary,applied,requiresRestart,at,traceId";

    /**
     * 保留行数上限。
     */
    private static final int MAX_ROWS = 2000;

    /**
     * 超限时一次清理的行数。
     */
    private static final int PRUNE_ROWS = 200;

    private final Engine engine;
    private final boolean available;
    private final Path filePath;

    /**
     * 构造：按策略文件路径推导审计文件（{@code <policy>.audit.csv}）。
     *
     * @param policyFile 策略文件路径
     */
    public FilePolicyAuditStore(Path policyFile) {
        Engine created = null;
        boolean ok = false;
        Path auditFile = policyFile == null ? null
                : policyFile.resolveSibling(policyFile.getFileName() + ".audit.csv");
        try {
            if (auditFile == null) {
                throw new IOException("策略文件路径为空");
            }
            created = newFileEngine();
            if (created instanceof FileEngine fileEngine) {
                ensureSeedFile(auditFile);
                fileEngine.syncOnWrite(true).load(TABLE, auditFile.toString(), "csv");
                ok = true;
            }
        } catch (IOException | RuntimeException e) {
            log.warn("[policy:audit] 审计文件存储不可用（回落内存环形）: {}", e.getMessage());
        }
        this.engine = created;
        this.available = ok;
        this.filePath = ok ? auditFile : null;
    }

    /**
     * 经 SPI 新建 file 引擎（与 {@code FilePolicyStore} 同口径，不共用 load 状态）。
     *
     * @return 引擎实例，未注册返回 null
     */
    private static Engine newFileEngine() {
        try {
            return com.chua.common.support.spi.ServiceProvider.of(Engine.class).getNewExtension("file");
        } catch (RuntimeException e) {
            return Engine.create("file");
        }
    }

    /**
     * 确保种子文件存在（含表头）。
     *
     * @param file 审计文件
     * @throws IOException 建文件失败
     */
    private static void ensureSeedFile(Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (!Files.exists(file)) {
            Files.writeString(file, HEADER + "\n", StandardCharsets.UTF_8);
            log.info("[policy:audit] 已创建审计文件: {}", file.toAbsolutePath());
        }
    }

    @Override
    public boolean available() {
        return available;
    }

    /**
     * 审计文件路径（排查用）。
     *
     * @return 路径，不可用时为 null
     */
    public Path filePath() {
        return filePath;
    }

    @Override
    public void append(PolicyAuditEntry entry) {
        if (!available || entry == null) {
            return;
        }
        try {
            engine.executeSql("insert into " + TABLE
                            + "(module, configKey, action, valueSummary, applied, requiresRestart, at, traceId)"
                            + " values(?, ?, ?, ?, ?, ?, ?, ?)",
                    nvl(entry.module()), nvl(entry.configKey()), nvl(entry.action()),
                    nvl(entry.valueSummary()), String.valueOf(entry.applied()),
                    String.valueOf(entry.requiresRestart()),
                    entry.at() == null ? Instant.now().toString() : entry.at().toString(),
                    nvl(entry.traceId()));
            pruneIfNeeded();
        } catch (RuntimeException e) {
            log.warn("[policy:audit] 审计追加失败: {}.{} - {}", entry.module(), entry.configKey(), e.getMessage());
        }
    }

    @Override
    public List<PolicyAuditEntry> tail(int limit) {
        if (!available) {
            return Collections.emptyList();
        }
        int max = limit <= 0 ? 100 : Math.min(limit, MAX_ROWS);
        try {
            List<Map<String, Object>> rows = engine.querySql(
                    "select * from " + TABLE + " order by at desc limit " + max);
            List<PolicyAuditEntry> result = new ArrayList<>(rows.size());
            for (Map<String, Object> row : rows) {
                result.add(toEntry(row));
            }
            return result;
        } catch (RuntimeException e) {
            log.warn("[policy:audit] 审计读取失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 超限裁剪：删最旧的若干行（按 at 升序取）。
     */
    private void pruneIfNeeded() {
        try {
            List<Map<String, Object>> countRows = engine.querySql(
                    "select count(*) as c from " + TABLE);
            long total = 0L;
            if (!countRows.isEmpty()) {
                Object c = countRows.get(0).get("c");
                if (c != null) {
                    total = Long.parseLong(String.valueOf(c));
                }
            }
            if (total <= MAX_ROWS) {
                return;
            }
            List<Map<String, Object>> oldest = engine.querySql(
                    "select at from " + TABLE + " order by at asc limit " + PRUNE_ROWS);
            for (Map<String, Object> row : oldest) {
                Object at = row.get("at");
                if (at != null) {
                    engine.executeSql("delete from " + TABLE + " where at = ?", String.valueOf(at));
                }
            }
            log.debug("[policy:audit] 已裁剪 {} 条最旧审计（当前 {} 行）", oldest.size(), total);
        } catch (RuntimeException e) {
            log.warn("[policy:audit] 审计裁剪失败: {}", e.getMessage());
        }
    }

    private static PolicyAuditEntry toEntry(Map<String, Object> row) {
        return new PolicyAuditEntry(text(row.get("module")), text(row.get("configKey")),
                text(row.get("action")), text(row.get("valueSummary")),
                Boolean.parseBoolean(text(row.get("applied"))),
                Boolean.parseBoolean(text(row.get("requiresRestart"))),
                parseInstant(text(row.get("at"))), text(row.get("traceId")));
    }

    private static Instant parseInstant(String text) {
        try {
            return text == null || text.isBlank() ? Instant.now() : Instant.parse(text);
        } catch (RuntimeException e) {
            return Instant.now();
        }
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }
}
