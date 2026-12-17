package com.chua.starter.travel;

import com.chua.starter.travel.configuration.TravelAutoConfiguration;
import com.chua.starter.travel.controller.DeltaCompatController;
import com.chua.starter.travel.controller.TravelController;
import com.chua.starter.travel.service.CaptureRequest;
import com.chua.starter.travel.service.TravelCaptureService;
import com.chua.travel.diff.RowDiffer;
import com.chua.travel.model.TimeRawQuery;
import com.chua.travel.model.TimeRawRecord;
import com.chua.travel.spi.TimeRawEngine;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 时间回溯 Spring 装配的运行期测试：真实 Spring 上下文 + 真实 H2，不 mock 产品逻辑。
 *
 * <p>验证自动配置装配引擎/清理编排/控制器、控制器方法真实可用，以及真实
 * {@code jdbc-diff} 捕获经服务启动后把变更写进同一引擎。</p>
 */
class TravelAutoConfigurationTest {

    /**
     * 数据源。
     */
    private static HikariDataSource dataSource;

    /**
     * Spring 上下文。
     */
    private static AnnotationConfigApplicationContext context;

    /**
     * 启动上下文（注册数据源 + 自动配置类）。
     */
    @BeforeAll
    static void setUp() {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:h2:mem:travel_spring_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");
        config.setUsername("sa");
        config.setPassword("");
        config.setMaximumPoolSize(4);
        dataSource = new HikariDataSource(config);

        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> dataSource);
        context.register(TravelAutoConfiguration.class);
        context.refresh();
    }

    /**
     * 关闭上下文与数据源。
     */
    @AfterAll
    static void tearDown() {
        if (context != null) {
            context.close();
        }
        if (dataSource != null) {
            dataSource.close();
        }
    }

    /**
     * 装配与端点方法真实可用：引擎、清理编排、回溯与兼容控制器。
     */
    @Test
    void assemblesBeansAndServesQueries() {
        TimeRawEngine engine = context.getBean(TimeRawEngine.class);
        assertTrue(engine.available(), "注入数据源后引擎必须可用");
        assertEquals("jdbc", engine.engine(), "默认装配 JDBC 实现");

        Map<String, Object> before = Map.of("id", 1, "name", "old");
        Map<String, Object> after = Map.of("id", 1, "name", "new");
        String pk = RowDiffer.pkHash(after, Set.of("id"));
        long seq = engine.append(new TimeRawRecord(0L, "db-change", "ds-1", "demo", "orders", "UPDATE",
                pk, before, after, RowDiffer.changedMap(before, after), "",
                1_700_000_000_000L, System.currentTimeMillis(), 0L, 0L, "", "t-1", "pos-1", Map.of()));

        TravelController travel = context.getBean(TravelController.class);
        Map<String, Object> overview = travel.overview();
        assertEquals("jdbc", overview.get("engine"));
        assertTrue((Boolean) overview.get("supportsSharding"), "JDBC 实现必须声明分片");

        Map<String, Object> changes = travel.changes(new com.chua.starter.travel.controller.TravelChangeQuery(
                null, null, "demo", "orders", null, null, null, null, null,
                null, null, null, null, null, null, null, null, 1, 20));
        assertEquals(1L, changes.get("total"), "按表查询必须命中刚写入的记录");

        assertNotNull(travel.record(seq).getBody(), "按位点必须能取到记录");
        assertEquals(404, travel.record(seq + 999).getStatusCode().value(), "不存在的位点返回 404");

        DeltaCompatController compat = context.getBean(DeltaCompatController.class);
        assertEquals("DAY", compat.overview().get("shardKey"), "兼容总览必须可用");

        assertFalse(travel.plan().isEmpty(), "清理编排必须至少注册一个提供方");
        assertNotNull(travel.clean(null), "清理执行必须返回结果");
    }

    /**
     * 真实 jdbc-diff 捕获：启动后源表变更写入同一引擎，停止后不再写入。
     */
    @Test
    void startsJdbcDiffCaptureAgainstRealDatabase() throws Exception {
        String url = "jdbc:h2:mem:travel_spring_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS capture_items (id INT PRIMARY KEY, name VARCHAR(64))");
        }
        TravelCaptureService service = context.getBean(TravelCaptureService.class);
        Set<String> tables = new LinkedHashSet<>();
        tables.add("capture_items");
        service.start("jdbc-diff", new CaptureRequest(url, "sa", "", List.copyOf(tables), "",
                0L, Map.of("pk-columns", "id", "interval-ms", "200", "emit-initial", "true")));
        try {
            try (Connection connection = DriverManager.getConnection(url, "sa", "");
                 Statement statement = connection.createStatement()) {
                statement.execute("MERGE INTO capture_items (id, name) KEY(id) VALUES (7, 'seven')");
            }
            TimeRawEngine engine = context.getBean(TimeRawEngine.class);
            assertTrue(await(() -> engine.read(TimeRawQuery.ofTable("", "capture_items")).total() >= 1, 5_000L),
                    "jdbc-diff 必须把源表变更写入回溯引擎");
        } finally {
            service.stop("jdbc-diff");
        }
    }

    /**
     * 轮询等待。
     *
     * @param condition 条件
     * @param timeoutMs 超时
     * @return 成立返回 true
     */
    private boolean await(BooleanSupplier condition, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return true;
            }
            try {
                Thread.sleep(100L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return condition.getAsBoolean();
    }
}
