package com.chua.starter.lowcode.store;

import com.chua.starter.lowcode.entity.LowcodePage;
import com.chua.starter.lowcode.entity.LowcodePageStatus;
import com.chua.starter.lowcode.entity.LowcodePageType;
import com.chua.starter.lowcode.entity.LowcodePageVersion;
import lombok.extern.slf4j.Slf4j;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 低代码页面的 JDBC 存储。
 *
 * <p>表 {@code sys_lowcode_page} 与宿主业务库同库，构造时建表（幂等）。
 * 不做缓存：页面数量小、编辑频率低，直接读库避免多实例下的内容漂移。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class LowcodePageStore implements LowcodePageRepository {

    /**
     * 表名。
     */
    private static final String TABLE = "sys_lowcode_page";

    /**
     * 发布快照表名。
     */
    private static final String VERSION_TABLE = "sys_lowcode_page_version";

    /**
     * 查询列清单，保证读取顺序与 {@link #read(ResultSet)} 一致。
     */
    private static final String COLUMNS = "id, page_code, page_name, page_type, schema_json, status,"
            + " version, published_version, published_schema, gmt_create, gmt_modified";

    /**
     * 数据源。
     */
    private final DataSource dataSource;

    /**
     * 构造存储并确保表存在。
     *
     * @param dataSource 宿主数据源
     */
    public LowcodePageStore(DataSource dataSource) {
        this.dataSource = dataSource;
        ensureTable();
    }

    /**
     * 建表（幂等）：页面表 + 发布快照表。
     */
    private void ensureTable() {
        String pageSql = "CREATE TABLE IF NOT EXISTS " + TABLE + " ("
                + "id VARCHAR(64) NOT NULL PRIMARY KEY,"
                + "page_code VARCHAR(128) NOT NULL,"
                + "page_name VARCHAR(255) NULL,"
                + "page_type VARCHAR(32) NOT NULL DEFAULT 'PAGE',"
                + "schema_json LONGTEXT NULL,"
                + "status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',"
                + "version INT NOT NULL DEFAULT 0,"
                + "published_version INT NOT NULL DEFAULT 0,"
                + "published_schema LONGTEXT NULL,"
                + "gmt_create BIGINT NULL,"
                + "gmt_modified BIGINT NULL,"
                + "UNIQUE KEY uk_lowcode_page_code (page_code)"
                + ")";
        String versionSql = "CREATE TABLE IF NOT EXISTS " + VERSION_TABLE + " ("
                + "id VARCHAR(64) NOT NULL PRIMARY KEY,"
                + "page_id VARCHAR(64) NOT NULL,"
                + "version_no INT NOT NULL,"
                + "page_name VARCHAR(255) NULL,"
                + "page_type VARCHAR(32) NOT NULL DEFAULT 'PAGE',"
                + "schema_json LONGTEXT NULL,"
                + "gmt_create BIGINT NULL,"
                + "UNIQUE KEY uk_lowcode_page_version (page_id, version_no)"
                + ")";
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute(pageSql);
            statement.execute(versionSql);
        } catch (SQLException | RuntimeException e) {
            // 数据源不可用时只降级为不可持久化，不拖垮应用启动。
            log.warn("[lowcode] 建表失败（页面将不可持久化）: {}", e.getMessage());
        }
    }

    /**
     * 按条件分页查询。
     *
     * @param keyword  名称/编码关键字，空串不过滤
     * @param type     类型，空串不过滤
     * @param status   状态，空串不过滤
     * @param offset   偏移量
     * @param limit    条数
     * @return 页面列表
     */
    public List<LowcodePage> list(String keyword, String type, String status, int offset, int limit) {
        StringBuilder sql = new StringBuilder("SELECT " + COLUMNS + " FROM " + TABLE + " WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        appendFilters(sql, args, keyword, type, status);
        sql.append(" ORDER BY gmt_modified DESC LIMIT ? OFFSET ?");
        args.add(limit);
        args.add(offset);
        List<LowcodePage> result = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            bind(statement, args);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    result.add(read(rs));
                }
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("[lowcode] 查询页面列表失败: {}", e.getMessage());
        }
        return result;
    }

    /**
     * 统计符合条件的页面数。
     *
     * @param keyword 名称/编码关键字，空串不过滤
     * @param type    类型，空串不过滤
     * @param status  状态，空串不过滤
     * @return 总数
     */
    public long count(String keyword, String type, String status) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(1) FROM " + TABLE + " WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        appendFilters(sql, args, keyword, type, status);
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            bind(statement, args);
            try (ResultSet rs = statement.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("[lowcode] 统计页面数量失败: {}", e.getMessage());
            return 0L;
        }
    }

    /**
     * 按主键读取。
     *
     * @param id 主键
     * @return 页面
     */
    public Optional<LowcodePage> get(String id) {
        String sql = "SELECT " + COLUMNS + " FROM " + TABLE + " WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(read(rs));
                }
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("[lowcode] 读取页面失败: id={}, {}", id, e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * 按编码读取（用于编码唯一性校验）。
     *
     * @param code 页面编码
     * @return 页面
     */
    public Optional<LowcodePage> getByCode(String code) {
        String sql = "SELECT " + COLUMNS + " FROM " + TABLE + " WHERE page_code = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, code);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(read(rs));
                }
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("[lowcode] 按编码读取页面失败: code={}, {}", code, e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * 保存页面：存在则更新，不存在则插入。
     *
     * @param page 页面
     */
    public void save(LowcodePage page) {
        if (get(page.id()).isPresent()) {
            update(page);
        } else {
            insert(page);
        }
    }

    /**
     * 插入新页面。
     *
     * @param page 页面
     */
    private void insert(LowcodePage page) {
        String sql = "INSERT INTO " + TABLE
                + " (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bindPage(statement, page);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("页面保存失败: " + page.code() + " - " + e.getMessage(), e);
        }
    }

    /**
     * 更新已有页面。
     *
     * @param page 页面
     */
    private void update(LowcodePage page) {
        String sql = "UPDATE " + TABLE + " SET page_name = ?, page_type = ?, schema_json = ?, status = ?,"
                + " version = ?, published_version = ?, published_schema = ?, gmt_modified = ? WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, page.name());
            statement.setString(2, page.type());
            statement.setString(3, page.schema());
            statement.setString(4, page.status());
            statement.setInt(5, page.version());
            statement.setInt(6, page.publishedVersion());
            statement.setString(7, page.publishedSchema());
            statement.setLong(8, page.gmtModified());
            statement.setString(9, page.id());
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("页面更新失败: " + page.code() + " - " + e.getMessage(), e);
        }
    }

    /**
     * 删除页面。
     *
     * @param id 主键
     * @return 是否删除成功
     */
    public boolean delete(String id) {
        String sql = "DELETE FROM " + TABLE + " WHERE id = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("页面删除失败: " + id + " - " + e.getMessage(), e);
        }
    }

    /**
     * 追加过滤条件。
     *
     * @param sql     语句
     * @param args    参数
     * @param keyword 关键字
     * @param type    类型
     * @param status  状态
     */
    private void appendFilters(StringBuilder sql, List<Object> args, String keyword, String type, String status) {
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (page_name LIKE ? OR page_code LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
        }
        if (type != null && !type.isBlank()) {
            sql.append(" AND page_type = ?");
            args.add(type.trim());
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = ?");
            args.add(status.trim());
        }
    }

    /**
     * 绑定参数。
     *
     * @param statement 语句
     * @param args      参数
     * @throws SQLException 绑定失败
     */
    private void bind(PreparedStatement statement, List<Object> args) throws SQLException {
        for (int i = 0; i < args.size(); i++) {
            statement.setObject(i + 1, args.get(i));
        }
    }

    /**
     * 绑定整行页面参数。
     *
     * @param statement 语句
     * @param page      页面
     * @throws SQLException 绑定失败
     */
    private void bindPage(PreparedStatement statement, LowcodePage page) throws SQLException {
        statement.setString(1, page.id());
        statement.setString(2, page.code());
        statement.setString(3, page.name());
        statement.setString(4, page.type());
        statement.setString(5, page.schema());
        statement.setString(6, page.status());
        statement.setInt(7, page.version());
        statement.setInt(8, page.publishedVersion());
        statement.setString(9, page.publishedSchema());
        statement.setLong(10, page.gmtCreate());
        statement.setLong(11, page.gmtModified());
    }

    /**
     * 把结果行读成页面。
     *
     * @param rs 结果集
     * @return 页面
     * @throws SQLException 读取失败
     */
    private LowcodePage read(ResultSet rs) throws SQLException {
        return new LowcodePage(
                rs.getString("id"),
                rs.getString("page_code"),
                rs.getString("page_name"),
                normalType(rs.getString("page_type")),
                rs.getString("schema_json"),
                normalStatus(rs.getString("status")),
                rs.getInt("version"),
                rs.getInt("published_version"),
                rs.getString("published_schema"),
                rs.getLong("gmt_create"),
                rs.getLong("gmt_modified"));
    }

    /**
     * 归一页面类型，未知值回落 PAGE。
     *
     * @param value 原值
     * @return 类型名
     */
    private String normalType(String value) {
        if (value == null) {
            return LowcodePageType.PAGE.name();
        }
        try {
            return LowcodePageType.valueOf(value).name();
        } catch (IllegalArgumentException e) {
            return LowcodePageType.PAGE.name();
        }
    }

    /**
     * 归一页面状态，未知值回落 DRAFT。
     *
     * @param value 原值
     * @return 状态名
     */
    private String normalStatus(String value) {
        if (value == null) {
            return LowcodePageStatus.DRAFT.name();
        }
        try {
            return LowcodePageStatus.valueOf(value).name();
        } catch (IllegalArgumentException e) {
            return LowcodePageStatus.DRAFT.name();
        }
    }

    /**
     * 写入发布快照：同页面同版本已存在时覆盖内容。
     *
     * @param version 快照
     */
    @Override
    public void saveVersion(LowcodePageVersion version) {
        String deleteSql = "DELETE FROM " + VERSION_TABLE + " WHERE page_id = ? AND version_no = ?";
        String insertSql = "INSERT INTO " + VERSION_TABLE
                + " (id, page_id, version_no, page_name, page_type, schema_json, gmt_create)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement delete = connection.prepareStatement(deleteSql)) {
                delete.setString(1, version.pageId());
                delete.setInt(2, version.versionNo());
                delete.executeUpdate();
            }
            try (PreparedStatement insert = connection.prepareStatement(insertSql)) {
                insert.setString(1, version.id());
                insert.setString(2, version.pageId());
                insert.setInt(3, version.versionNo());
                insert.setString(4, version.name());
                insert.setString(5, version.type());
                insert.setString(6, version.schema());
                insert.setLong(7, version.gmtCreate());
                insert.executeUpdate();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("发布快照写入失败: " + version.pageId() + "#" + version.versionNo()
                    + " - " + e.getMessage(), e);
        }
    }

    /**
     * 列出页面的发布快照。
     *
     * @param pageId 页面主键
     * @param limit  条数上限
     * @return 快照列表，按版本号倒序
     */
    @Override
    public List<LowcodePageVersion> listVersions(String pageId, int limit) {
        String sql = "SELECT id, page_id, version_no, page_name, page_type, schema_json, gmt_create FROM "
                + VERSION_TABLE + " WHERE page_id = ? ORDER BY version_no DESC LIMIT ?";
        List<LowcodePageVersion> result = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, pageId);
            statement.setInt(2, limit);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    result.add(readVersion(rs));
                }
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("[lowcode] 查询发布快照失败: pageId={}, {}", pageId, e.getMessage());
        }
        return result;
    }

    /**
     * 读取指定版本快照。
     *
     * @param pageId    页面主键
     * @param versionNo 版本号
     * @return 快照
     */
    @Override
    public Optional<LowcodePageVersion> getVersion(String pageId, int versionNo) {
        String sql = "SELECT id, page_id, version_no, page_name, page_type, schema_json, gmt_create FROM "
                + VERSION_TABLE + " WHERE page_id = ? AND version_no = ?";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, pageId);
            statement.setInt(2, versionNo);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(readVersion(rs));
                }
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("[lowcode] 读取发布快照失败: pageId={}, versionNo={}, {}", pageId, versionNo, e.getMessage());
        }
        return Optional.empty();
    }

    /**
     * 把结果行读成发布快照。
     *
     * @param rs 结果集
     * @return 快照
     * @throws SQLException 读取失败
     */
    private LowcodePageVersion readVersion(ResultSet rs) throws SQLException {
        return new LowcodePageVersion(
                rs.getString("id"),
                rs.getString("page_id"),
                rs.getInt("version_no"),
                rs.getString("page_name") == null ? "" : rs.getString("page_name"),
                normalType(rs.getString("page_type")),
                rs.getString("schema_json"),
                rs.getLong("gmt_create"));
    }

    /**
     * 按保留策略裁剪快照：当前发布版本永不删除。
     *
     * @param pageId             页面主键
     * @param keep               保留条数，0 不按条数裁剪
     * @param beforeMillis       超龄截止时间，0 不按时间裁剪
     * @param protectedVersionNo 必须保留的版本号，0 表示无保护版本
     * @return 实际删除条数
     */
    @Override
    public int pruneVersions(String pageId, int keep, long beforeMillis, int protectedVersionNo) {
        if (keep <= 0 && beforeMillis <= 0) {
            return 0;
        }
        String selectSql = "SELECT id, version_no, gmt_create FROM " + VERSION_TABLE
                + " WHERE page_id = ? ORDER BY version_no DESC";
        List<String> doomed = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(selectSql)) {
            statement.setString(1, pageId);
            try (ResultSet rs = statement.executeQuery()) {
                int index = 0;
                while (rs.next()) {
                    int versionNo = rs.getInt("version_no");
                    long created = rs.getLong("gmt_create");
                    boolean overCount = keep > 0 && index >= keep;
                    boolean overAge = beforeMillis > 0 && created > 0 && created < beforeMillis;
                    if ((overCount || overAge) && versionNo != protectedVersionNo) {
                        doomed.add(rs.getString("id"));
                    }
                    index++;
                }
            }
        } catch (SQLException | RuntimeException e) {
            log.warn("[lowcode] 解析待清理快照失败: pageId={}, {}", pageId, e.getMessage());
            return 0;
        }
        if (doomed.isEmpty()) {
            return 0;
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(doomed.size(), "?"));
        String deleteSql = "DELETE FROM " + VERSION_TABLE + " WHERE id IN (" + placeholders + ")";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(deleteSql)) {
            for (int i = 0; i < doomed.size(); i++) {
                statement.setString(i + 1, doomed.get(i));
            }
            int removed = statement.executeUpdate();
            log.info("[lowcode] 快照裁剪 pageId={} 删除 {} 条（保留 {} 条，保护 v{}）",
                    pageId, removed, keep, protectedVersionNo);
            return removed;
        } catch (SQLException | RuntimeException e) {
            log.warn("[lowcode] 快照裁剪失败: pageId={}, {}", pageId, e.getMessage());
            return 0;
        }
    }
}
