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
                0L, Map.of("pk-columns", "id", "interval-ms", "100", "emit-initial", "true")));
        try {
            try (Connection connection = DriverManager.getConnection(url, "sa", "");
                 Statement statement = connection.createStatement()) {
                statement.execute("MERGE INTO capture_items (id, name) KEY(id) VALUES (7, 'seven')");
            }
            TimeRawEngine engine = context.getBean(TimeRawEngine.class);
            assertTrue(await(() -> engine.read(TimeRawQuery.ofTable("", "capture_items")).total() >= 1, 10_000L),
                    "jdbc-diff 必须把源表变更写入回溯引擎");
        } finally {
            service.stop("jdbc-diff");
        }
    }

    /**
     * 兼容端点把数据湖事件按旧形状输出（pipelineId/topics/payload 从标签与载荷还原）。
     */
    @Test
    void deltaCompatMirrorsPipelineEvents() {
        TimeRawEngine engine = context.getBean(TimeRawEngine.class);
        long seq = engine.append(new TimeRawRecord(0L, "datalake-event", "p1",
                "", "", "", "", null, null, null,
                "{\"x\":1}", System.currentTimeMillis(), System.currentTimeMillis(), 0L, 0L,
                "", "trace-1", "", Map.of("pipelineId", "p1", "topics", "a,b", "serviceId", "svc-1")));

        DeltaCompatController compat = context.getBean(DeltaCompatController.class);
        Map<String, Object> row = compat.asOfSeq(seq).stream()
                .filter(item -> Long.valueOf(seq).equals(item.get("seq")))
                .findFirst()
                .orElseThrow();
        assertEquals("p1", row.get("pipelineId"), "pipelineId 必须从标签还原");
        assertEquals("svc-1", row.get("serviceId"), "serviceId 必须从标签还原");
        assertEquals(List.of("a", "b"), row.get("topics"), "topics 必须还原为列表");
        assertEquals(Map.of("x", 1), row.get("payload"), "payload 必须还原为对象");

        Map<String, Object> page = compat.rangePage(null, null, null, null, 1, 20);
        assertTrue((Long) page.get("total") >= 1L, "区间分页必须能读到事件");
        assertFalse(compat.shards().isEmpty(), "分片盘点不能为空");
    }

    /**
     * 捕获服务边界：未知实现拒绝、重复启动拒绝、重复停止幂等。
     */
    @Test
    void captureServiceRejectsUnknownAndDuplicateStarts() throws Exception {
        TravelCaptureService service = context.getBean(TravelCaptureService.class);
        String url = "jdbc:h2:mem:travel_spring_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS edge_items (id INT PRIMARY KEY, name VARCHAR(64))");
        }
        CaptureRequest request = new CaptureRequest(url, "sa", "", List.of("edge_items"), "",
                0L, Map.of("pk-columns", "id", "interval-ms", "200"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> service.start("not-exists", request), "未知捕获实现必须明确拒绝");

        service.start("jdbc-diff", request);
        try {
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> service.start("jdbc-diff", request), "同名重复启动必须拒绝");
            assertTrue(service.status().stream().anyMatch(row -> "jdbc-diff".equals(row.get("name"))),
                    "运行中实例必须出现在状态里");
        } finally {
            service.stop("jdbc-diff");
        }
        service.stop("jdbc-diff");
    }

    /**
     * 按 {@code plugin.travel.engine=memory} 选择内存实现（无数据源也可用）。
     */
    @Test
    void selectsMemoryEngineByProperty() {
        AnnotationConfigApplicationContext ctx = new AnnotationConfigApplicationContext();
        ctx.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource(
                "travel-test", Map.of("plugin.travel.engine", "memory")));
        ctx.register(TravelAutoConfiguration.class);
        ctx.refresh();
        try {
            TimeRawEngine mem = ctx.getBean(TimeRawEngine.class);
            assertEquals("memory", mem.engine(), "配置为 memory 时必须装配内存实现");
            assertTrue(mem.supportsSharding(), "内存实现与 JDBC 保持同一能力形状");
        } finally {
            ctx.close();
        }
    }

    /**
     * 回滚预览端点：只返回反做计划，不执行写入。
     */
    @Test
    void rollbackPreviewIsReadOnlyPlan() {
        TimeRawEngine engine = context.getBean(TimeRawEngine.class);
        Map<String, Object> before = Map.of("id", 5, "name", "old");
        Map<String, Object> after = Map.of("id", 5, "name", "new");
        String pk = RowDiffer.pkHash(after, Set.of("id"));
        long seq = engine.append(new TimeRawRecord(0L, "db-change", "ds-1", "demo", "rb_orders", "UPDATE",
                pk, before, after, RowDiffer.changedMap(before, after), "",
                1_700_000_000_000L, System.currentTimeMillis(), 0L, 0L, "", "", "", Map.of()));

        TravelController travel = context.getBean(TravelController.class);
        Map<String, Object> out = travel.rollbackPreview("demo", "rb_orders", pk);
        assertEquals(1, out.get("versions"), "必须读到该行的一个版本");
        List<?> operations = (List<?>) out.get("operations");
        assertFalse(operations.isEmpty(), "必须生成反做计划");
        Map<?, ?> operation = (Map<?, ?>) operations.get(0);
        assertEquals("UPDATE", operation.get("op"), "修改的反做仍是修改");
        assertNotNull(operation.get("sql"), "必须给出参数化 SQL");
        assertEquals(engine.get(seq).pkHash(), pk, "预览不得改动原记录");
    }

    /**
     * 每日统计：字段齐全、总量与四类之和一致、按日期升序。
     */
    @Test
    void statsAggregatesByDayAndOperation() {
        TimeRawEngine engine = context.getBean(TimeRawEngine.class);
        engine.append(new TimeRawRecord(0L, "db-change", "ds-1", "demo", "stats_t", "UPDATE",
                "pk1", Map.of("id", 1, "v", 1), Map.of("id", 1, "v", 2),
                RowDiffer.changedMap(Map.of("id", 1, "v", 1), Map.of("id", 1, "v", 2)),
                "", System.currentTimeMillis(), System.currentTimeMillis(), 0L, 0L, "", "", "", Map.of()));

        TravelController travel = context.getBean(TravelController.class);
        long now = System.currentTimeMillis();
        var probe = engine.read(new com.chua.travel.model.TimeRawQuery(null, null, null, null, null,
                null, null, null, null, null, null, null,
                new com.chua.travel.model.TimeRawWindow(now - 86_400_000L * 30, now + 1_000L), null, 1, 1_000));
        assertEquals(1, Math.min(1, (int) probe.total()),
                "按落库时间窗必须能读回记录（分片名大小写回归）: total=" + probe.total()
                        + ", maxSeq=" + engine.maxSeq() + ", shards=" + engine.shardTables());
        Map<String, Object> stats = travel.stats(30);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> days = (List<Map<String, Object>>) stats.get("days");
        @SuppressWarnings("unchecked")
        Map<String, Object> totals = (Map<String, Object>) stats.get("totals");
        assertFalse(days.isEmpty(), "必须返回每日统计");
        assertEquals(Boolean.FALSE, stats.get("truncated"), "小数据量不应标记截断");
        int sum = (Integer) totals.get("insert") + (Integer) totals.get("update")
                + (Integer) totals.get("delete") + (Integer) totals.get("event");
        assertEquals(totals.get("total"), sum, "总量必须等于四类之和");
        Map<String, Object> today = days.get(days.size() - 1);
        assertTrue((Integer) today.get("update") >= 1, "今天至少有一条刚写入的修改");
        assertTrue(today.containsKey("insert") && today.containsKey("delete"), "每行必须带四类计数");
    }

    /**
     * 洞察端点：热点表、热点行与 24 小时分布按同一时间窗聚合，只统计数据库行变更。
     */
    @Test
    @SuppressWarnings("unchecked")
    void insightsAggregatesHotTablesHotRowsAndHourly() {
        TimeRawEngine engine = context.getBean(TimeRawEngine.class);
        long now = System.currentTimeMillis();
        String pkOne = RowDiffer.pkHash(Map.of("id", 101, "v", 2), Set.of("id"));
        String pkTwo = RowDiffer.pkHash(Map.of("id", 102), Set.of("id"));
        engine.append(new TimeRawRecord(0L, "db-change", "ds-1", "demo", "insight_pay", "UPDATE",
                pkOne, Map.of("id", 101, "v", 1), Map.of("id", 101, "v", 2),
                RowDiffer.changedMap(Map.of("id", 101, "v", 1), Map.of("id", 101, "v", 2)),
                "", now, now, 0L, 0L, "", "", "", Map.of()));
        engine.append(new TimeRawRecord(0L, "db-change", "ds-1", "demo", "insight_pay", "UPDATE",
                pkOne, Map.of("id", 101, "v", 2), Map.of("id", 101, "v", 3),
                RowDiffer.changedMap(Map.of("id", 101, "v", 2), Map.of("id", 101, "v", 3)),
                "", now, now, 0L, 0L, "", "", "", Map.of()));
        engine.append(new TimeRawRecord(0L, "db-change", "ds-1", "demo", "insight_pay", "DELETE",
                pkTwo, Map.of("id", 102), null, null,
                "", now, now, 0L, 0L, "", "", "", Map.of()));
        engine.append(new TimeRawRecord(0L, "datalake-event", "svc-1", "", "", "", "",
                null, null, null, "{\"ok\":true}", now, now, 0L, 0L, "", "trace-1", "",
                Map.of("pipelineId", "p-insight")));

        TravelController travel = context.getBean(TravelController.class);
        Map<String, Object> out = travel.insights(30, 8);
        assertEquals(Boolean.FALSE, out.get("truncated"), "小数据量不应标记截断");
        assertTrue(((Number) out.get("scanned")).longValue() >= 4L, "扫描条数必须包含新写入的记录");

        List<Map<String, Object>> tables = (List<Map<String, Object>>) out.get("tables");
        Map<String, Object> pay = tables.stream()
                .filter(row -> "insight_pay".equals(row.get("table")))
                .findFirst()
                .orElseThrow();
        assertEquals(3, pay.get("count"), "insight_pay 必须聚合到 3 次行变更（事件不计入表排行）");
        assertEquals(2, pay.get("update"), "两次修改");
        assertEquals(1, pay.get("delete"), "一次删除");
        assertEquals("DELETE", pay.get("lastOp"), "最近一次操作是删除");
        assertTrue(tables.stream().noneMatch(row -> "".equals(row.get("table"))), "数据湖事件不进入表排行");

        List<Map<String, Object>> hotRows = (List<Map<String, Object>>) out.get("hotRows");
        Map<String, Object> hottest = hotRows.stream()
                .filter(row -> pkOne.equals(row.get("pkHash")) && "insight_pay".equals(row.get("table")))
                .findFirst()
                .orElseThrow();
        assertEquals(2, hottest.get("changes"), "pk1 的变更次数最多");
        assertEquals("UPDATE", hottest.get("lastOp"), "pk1 最近一次是修改");
        assertEquals(0, hotRows.indexOf(hottest), "热点行按变更次数降序，pk1 应排在最前");

        List<Integer> hourly = (List<Integer>) out.get("hourly");
        assertEquals(24, hourly.size(), "必须返回 24 个小时桶");
        int sum = hourly.stream().mapToInt(Integer::intValue).sum();
        assertEquals(((Number) out.get("scanned")).intValue(), sum, "小时分布之和等于扫描条数");
        int peak = ((Number) out.get("peakHour")).intValue();
        assertTrue(peak >= 0 && peak < 24, "峰值小时必须落在 0~23");
        assertTrue(hourly.get(peak) > 0, "峰值小时计数必须大于 0");
        Map<String, Object> totals = (Map<String, Object>) out.get("totals");
        assertTrue(((Number) totals.get("event")).intValue() >= 1, "事件必须计入合计");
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
