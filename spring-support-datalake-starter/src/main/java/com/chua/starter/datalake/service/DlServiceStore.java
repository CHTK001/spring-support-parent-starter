package com.chua.starter.datalake.service;

import lombok.extern.slf4j.Slf4j;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 数据湖服务定义的 JDBC 存储。
 *
 * <p>表 {@code sys_datalake_service} 与管线表同库；构造时建表（幂等）。
 * 不做缓存：服务数量小、读多写少，直接查库更简单，也避免重启后状态漂移。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class DlServiceStore {

    /**
     * 表名
     */
    private static final String TABLE = "sys_datalake_service";

    /**
     * 数据源
     */
    private final DataSource dataSource;

    /**
     * 构造存储并确保表存在。
     *
     * @param dataSource 宿主数据源
     */
    public DlServiceStore(DataSource dataSource) {
        this.dataSource = dataSource;
        ensureTable();
    }

    /**
     * 建表（幂等）。
     */
    private void ensureTable() {
        String sql = "CREATE TABLE IF NOT EXISTS " + TABLE + " ("
                + "id VARCHAR(128) NOT NULL PRIMARY KEY,"
                + "name VARCHAR(255) NULL,"
                + "pipeline_id VARCHAR(128) NULL,"
                + "collectors_json TEXT NULL,"
                + "enabled INT NOT NULL DEFAULT 0,"
                + "gmt_create BIGINT NULL,"
                + "gmt_modified BIGINT NULL"
                + ")";
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException | RuntimeException e) {
            // 数据源未就绪（如 AOT 后动态源尚未自举）时只降级为不可持久化，不拖垮应用启动。
            log.warn("[datalake-service] 建表失败（服务定义将不可持久化）: {}", e.getMessage());
        }
    }

    /**
     * 全部服务定义，按修改时间倒序。
     *
     * @return 定义列表
     */
    public List<DlServiceDefinition> list() {
        String sql = "SELECT id, name, pipeline_id, collectors_json, enabled, gmt_create, gmt_modified FROM "
                + TABLE + " ORDER BY gmt_modified DESC";
        List<DlServiceDefinition> result = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            while (rs.next()) {
                result.add(read(rs));
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("[datalake-service] 查询服务定义失败: {}", e.getMessage());
        }
        return result;
    }

    /**
     * 读取单个服务定义。
     *
     * @param id 服务标识
     * @return 定义
     */
    public Optional<DlServiceDefinition> get(String id) {
        String sql = "SELECT id, name, pipeline_id, collectors_json, enabled, gmt_create, gmt_modified FROM "
                + TABLE + " WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(read(rs));
                }
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("[datalake-service] 读取服务定义失败: id={}, {}", id, e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * 保存（存在即更新，保留创建时间）。
     *
     * @param definition 定义
     */
    public void save(DlServiceDefinition definition) {
        long now = System.currentTimeMillis();
        long created = get(definition.id()).map(DlServiceDefinition::gmtCreate).orElse(now);
        String sql = "INSERT INTO " + TABLE
                + " (id, name, pipeline_id, collectors_json, enabled, gmt_create, gmt_modified) VALUES (?, ?, ?, ?, ?, ?, ?) "
                + "ON DUPLICATE KEY UPDATE name = VALUES(name), pipeline_id = VALUES(pipeline_id),"
                + " collectors_json = VALUES(collectors_json), enabled = VALUES(enabled), gmt_modified = VALUES(gmt_modified)";
        String json = com.chua.common.support.lang.json.Json.toJson(definition.collectors());
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, definition.id());
            statement.setString(2, definition.name());
            statement.setString(3, definition.pipelineId());
            statement.setString(4, json);
            statement.setInt(5, definition.enabled() ? 1 : 0);
            statement.setLong(6, created);
            statement.setLong(7, now);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("服务定义保存失败: " + definition.id() + " - " + e.getMessage(), e);
        }
    }

    /**
     * 删除服务定义。
     *
     * @param id 服务标识
     * @return 是否删除成功
     */
    public boolean delete(String id) {
        String sql = "DELETE FROM " + TABLE + " WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("服务定义删除失败: " + id + " - " + e.getMessage(), e);
        }
    }

    /**
     * 把结果行读成定义。
     *
     * @param rs 结果集
     * @return 定义
     * @throws SQLException 读取失败
     */
    @SuppressWarnings("unchecked")
    private DlServiceDefinition read(ResultSet rs) throws SQLException {
        String json = rs.getString("collectors_json");
        List<DlServiceDefinition.CollectorSpec> collectors = List.of();
        if (json != null && !json.isBlank()) {
            try {
                List<Map> rows = com.chua.common.support.lang.json.Json.fromJsonToList(json, Map.class);
                List<DlServiceDefinition.CollectorSpec> parsed = new ArrayList<>();
                for (Map row : rows) {
                    Object sources = row.get("sources");
                    List<String> sourceList = new ArrayList<>();
                    if (sources instanceof Iterable<?> iterable) {
                        for (Object item : iterable) {
                            sourceList.add(String.valueOf(item));
                        }
                    }
                    parsed.add(new DlServiceDefinition.CollectorSpec(
                            row.get("kind") == null ? "passive" : String.valueOf(row.get("kind")),
                            String.valueOf(row.getOrDefault("type", "")),
                            row.get("config") instanceof java.util.Map
                                    ? (java.util.Map<String, Object>) row.get("config") : java.util.Map.of(),
                            sourceList));
                }
                collectors = parsed;
            } catch (RuntimeException e) {
                log.warn("[datalake-service] collectors_json 解析失败: id={}, {}", rs.getString("id"), e.getMessage());
            }
        }
        return new DlServiceDefinition(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("pipeline_id"),
                collectors,
                rs.getInt("enabled") == 1,
                rs.getLong("gmt_create"),
                rs.getLong("gmt_modified"));
    }
}
