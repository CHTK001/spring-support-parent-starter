package com.chua.starter.travel;

import com.chua.starter.travel.service.CaptureRequest;
import com.chua.starter.travel.service.TravelCaptureService;
import com.chua.travel.diff.RowDiffer;
import com.chua.travel.model.TimeRawQuery;
import com.chua.travel.model.TimeRawRecord;
import com.chua.travel.spi.TimeRawEngine;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.test.web.servlet.MockMvc;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 时间回溯 Spring 装配的运行期测试：真实 Spring 上下文 + 真实 H2 + MockMvc，不 mock 产品逻辑。
 *
 * <p>验证自动配置装配引擎/清理编排/控制器、端点真实可访问、以及真实 `jdbc-diff` 捕获
 * 经服务启动后能把变更写进同一引擎。</p>
 */
@SpringBootTest(classes = TravelAutoConfigurationTest.TestApplication.class)
@AutoConfigureMockMvc
class TravelAutoConfigurationTest {

    /**
     * 测试宿主：真实 H2 数据源。
     */
    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {

        /**
         * 数据源。
         *
         * @return H2 内存库
         */
        @Bean
        DataSource dataSource() {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl("jdbc:h2:mem:travel_spring_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE");
            config.setUsername("sa");
            config.setPassword("");
            config.setMaximumPoolSize(4);
            return new HikariDataSource(config);
        }
    }

    @Autowired
    private TimeRawEngine engine;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TravelCaptureService captureService;

    /**
     * 端点真实可访问：总览、变更分页、单条、兼容总览与清理。
     */
    @Test
    void exposesTravelAndCompatEndpoints() throws Exception {
        Map<String, Object> before = Map.of("id", 1, "name", "old");
        Map<String, Object> after = Map.of("id", 1, "name", "new");
        String pk = RowDiffer.pkHash(after, Set.of("id"));
        long seq = engine.append(new TimeRawRecord(0L, "db-change", "ds-1", "demo", "orders", "UPDATE",
                pk, before, after, RowDiffer.changedMap(before, after), "",
                1_700_000_000_000L, System.currentTimeMillis(), 0L, 0L, "", "t-1", "pos-1", Map.of()));

        mockMvc.perform(get("/v2/travel/overview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.engine").value("jdbc"))
                .andExpect(jsonPath("$.supportsSharding").value(true));

        mockMvc.perform(get("/v2/travel/changes").param("table", "orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.rows[0].changed.name.after").value("new"));

        mockMvc.perform(get("/v2/travel/records/{seq}", String.valueOf(seq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pkHash").value(pk));

        mockMvc.perform(get("/v2/delta-history/overview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shardKey").exists());

        mockMvc.perform(post("/v2/travel/clean"))
                .andExpect(status().isOk());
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
        Set<String> tables = new LinkedHashSet<>();
        tables.add("capture_items");
        captureService.start("jdbc-diff", new CaptureRequest(url, "sa", "", List.copyOf(tables), "",
                0L, Map.of("pk-columns", "id", "interval-ms", "200", "emit-initial", "true")));
        try {
            try (Connection connection = DriverManager.getConnection(url, "sa", "");
                 Statement statement = connection.createStatement()) {
                statement.execute("MERGE INTO capture_items (id, name) KEY(id) VALUES (7, 'seven')");
            }
            assertTrue(await(() -> engine.read(TimeRawQuery.ofTable("", "capture_items")).total() >= 1, 5_000L),
                    "jdbc-diff 必须把源表变更写入回溯引擎");
        } finally {
            captureService.stop("jdbc-diff");
        }
        mockMvc.perform(get("/v2/travel/changes").param("table", "capture_items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1));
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
