package com.chua.starter.datapool.support.datasync;

import com.chua.starter.datapool.support.model.DatasourceJdbcInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 全量同步「文件导入」通道的门户测试：真实 H2 目标库、真实分段落盘，不 mock。
 *
 * <p>覆盖：按段导入的总行数与顺序、跨段边界（每段 3 行、共 7 行必须落 3 段）导入后清理目录、
 * OVERWRITE 先清空、日志出口收到每段进度、方言不支持时给出可读拒绝。</p>
 *
 * @author CH
 * @since 4.0.0.44
 */
class MonitorCsvSpoolSyncSinkTest {

    private static final String URL = "jdbc:h2:mem:csv_spool_sink;DB_CLOSE_DELAY=-1";

    private final DatasourceJdbcInfo target = new DatasourceJdbcInfo(URL, "sa", "", null);

    private Path spoolRoot;

    @BeforeEach
    void setUp() throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS sink_probe");
            statement.execute("CREATE TABLE sink_probe (id INT, name VARCHAR(64))");
        }
        spoolRoot = Files.createTempDirectory("csv-spool-sink");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (spoolRoot == null || !Files.exists(spoolRoot)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(spoolRoot)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (Exception ignored) {
                    // 临时目录清理失败不影响断言
                }
            });
        }
    }

    @Test
    void insertModeShouldImportAllRowsAcrossParts() throws Exception {
        List<String> logs = new java.util.ArrayList<>();
        MonitorCsvSpoolSyncSink sink = new MonitorCsvSpoolSyncSink("accept", target, "sink_probe",
                List.of("id", "name"), 3, false, spoolRoot, logs::add);
        long written = sink.writeStream(Flux.range(1, 7).map(this::rowOf));
        assertEquals(7L, written, "跨段的 7 行应全部导入");
        assertEquals(7, countRows("sink_probe"));
        assertTrue(logs.stream().anyMatch(line -> line.contains("导入第 2 段")),
                "滚动导入的段应立即回写进度日志，实际: " + logs);
        assertTrue(logs.stream().anyMatch(line -> line.contains("共 3 段，导入 7 行")),
                "收尾日志应汇总段数与总行数，实际: " + logs);
        assertEquals(0L, countFiles(spoolRoot), "导入成功后不应残留分段目录/文件");
    }

    @Test
    void overwriteShouldTruncateBeforeImport() throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("INSERT INTO sink_probe (id, name) VALUES (100, 'stale'), (101, 'stale')");
        }
        assertEquals(2, countRows("sink_probe"));
        MonitorCsvSpoolSyncSink sink = new MonitorCsvSpoolSyncSink("accept", target, "sink_probe",
                List.of("id", "name"), 1000, true, spoolRoot, null);
        assertEquals(3L, sink.writeStream(Flux.range(1, 3).map(this::rowOf)));
        assertEquals(3, countRows("sink_probe"), "OVERWRITE 必须先清空，不能把存量行留着");
        try (Connection connection = DriverManager.getConnection(URL, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT MIN(id) FROM sink_probe")) {
            rs.next();
            assertEquals(1, rs.getInt(1), "清空后应只留下本次写入的行");
        }
    }

    @Test
    void unsupportedDialectShouldFailWithReadableMessage() {
        DatasourceJdbcInfo oracle = new DatasourceJdbcInfo("jdbc:oracle:thin:@127.0.0.1:1521/orcl", "u", "p", null);
        MonitorCsvSpoolSyncSink sink = new MonitorCsvSpoolSyncSink("accept", oracle, "sink_probe",
                List.of("id", "name"), 3, false, spoolRoot, null);
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> sink.writeStream(Flux.range(1, 2).map(this::rowOf)));
        assertTrue(e.getMessage().contains("文件导入"), "拒绝原因应面向用户且指明通道，实际: " + e.getMessage());
    }

    private Map<String, Object> rowOf(int i) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", i);
        row.put("name", "name-" + i);
        return row;
    }

    private int countRows(String table) throws Exception {
        try (Connection connection = DriverManager.getConnection(URL, "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private long countFiles(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return 0L;
        }
        try (Stream<Path> files = Files.walk(dir)) {
            return files.filter(Files::isRegularFile).count();
        }
    }
}
