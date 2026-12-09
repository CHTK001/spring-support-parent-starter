package com.chua.starter.datapool.support.spi.cdc.impl;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.starter.datapool.support.entity.MsDatasource;
import com.chua.starter.datapool.support.spi.cdc.CdcCapability;
import com.chua.starter.datapool.support.spi.cdc.CdcCapabilityProbe;
import lombok.extern.slf4j.Slf4j;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PostgreSQL 的 CDC 可用性探测。
 *
 * <p>逻辑复制需要 {@code wal_level=logical}，且账号具备 {@code REPLICATION} 属性
 * （这是角色属性，不是 GRANT 权限，用 {@code pg_roles.rolreplication} 判断）。</p>
 *
 * <p><b>本类只做探测，捕获实现尚未落地</b>：仓库内没有 pgoutput / wal2json 解码器，
 * 探测即便全部通过也只说明「源库具备条件」，不代表平台能消费。因此这里的结论一律带
 * 「捕获实现待接入」的提示，避免界面给出乐观结论而实际跑不起来。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Spi(value = CdcCapabilityProbe.SPI_NAME, order = 100)
public class PostgresqlCdcCapabilityProbe implements CdcCapabilityProbe {

    private static final List<String> TYPES = List.of("postgresql", "postgres", "pg", "pgsql");

    /**
     * 通用 JDBC 类型：台账里很多连接只登记为 {@code jdbc}，要用连接本身判断产品；
     * 不是 PostgreSQL 时返回 {@code null} 让注册表继续交给其它探测实现。
     */
    private static final List<String> GENERIC_TYPES = List.of("jdbc");

    @Override
    public String name() {
        return "postgresql";
    }

    @Override
    public boolean supports(String datasourceType) {
        if (datasourceType == null) {
            return false;
        }
        String normalized = datasourceType.trim().toLowerCase(Locale.ROOT);
        return TYPES.contains(normalized) || GENERIC_TYPES.contains(normalized);
    }

    @Override
    public CdcCapability probe(MsDatasource row, Connection connection) {
        String type = row == null || row.getDatasourceType() == null
                ? "" : row.getDatasourceType().trim().toLowerCase(Locale.ROOT);
        boolean generic = GENERIC_TYPES.contains(type);
        if (connection == null) {
            if (generic) {
                return null;
            }
            return CdcCapability.unavailable(
                    "无法建立连接，CDC 可用性未知",
                    List.of("数据源当前不可连接"),
                    List.of("先在数据源管理中通过「测试连接」，再重试探测"),
                    List.of());
        }
        if (generic) {
            Boolean postgresFamily = postgresFamily(connection);
            if (postgresFamily == null || !postgresFamily) {
                return null;
            }
        }

        List<CdcCapability.Check> checks = new ArrayList<>();
        List<String> reasons = new ArrayList<>();
        List<String> hints = new ArrayList<>();

        String walLevel;
        try {
            walLevel = scalar(connection, "SHOW wal_level");
        } catch (SQLException e) {
            log.warn("[cdc-probe] 读取 wal_level 失败: {}", e.getMessage());
            return CdcCapability.unavailable(
                    "读取 wal_level 失败：" + e.getMessage(),
                    List.of("SHOW wal_level 执行失败，可能是连接已失效"),
                    List.of("重新测试连接后重试"),
                    List.of());
        }

        boolean logical = "logical".equalsIgnoreCase(walLevel == null ? "" : walLevel.trim());
        checks.add(new CdcCapability.Check("wal_level", logical, walLevel, "logical"));
        if (!logical) {
            reasons.add("wal_level=" + (walLevel == null || walLevel.isBlank() ? "-" : walLevel.trim())
                    + "，只有 logical 级别才输出逻辑变更");
            hints.add("在 postgresql.conf 设置 wal_level=logical 并重启实例");
        }

        Boolean canReplicate = null;
        try {
            canReplicate = replicationAttribute(connection);
        } catch (SQLException e) {
            log.debug("[cdc-probe] 查询 rolreplication 失败，跳过权限检查: {}", e.getMessage());
        }
        if (canReplicate != null) {
            checks.add(new CdcCapability.Check("replication_role", canReplicate,
                    canReplicate ? "已具备" : "缺失", "REPLICATION 角色属性"));
            if (!canReplicate) {
                reasons.add("当前账号没有 REPLICATION 角色属性，无法创建逻辑复制槽");
                hints.add("ALTER ROLE <账号> WITH REPLICATION;");
            }
        }

        // 平台侧尚未实现 PG 捕获，结论必须诚实标注
        reasons.add("平台暂未接入 PostgreSQL 变更捕获实现（pgoutput / wal2json 解码器缺失）");
        hints.add("先按目标库需求评估：可改用 MySQL CDC，或按服务管理接入外部 CDC 组件");

        checks.add(new CdcCapability.Check("capture_impl", false, "未实现", "pgoutput 解码器"));

        return CdcCapability.unavailable(
                "源库条件" + (reasons.size() > 1 ? "未满足" : "已满足") + "，但平台捕获实现待接入",
                reasons, hints, checks);
    }

    /**
     * 查询单值。
     *
     * @param connection 连接
     * @param sql        单列查询
     * @return 首行首列；无结果返回 null
     * @throws SQLException 查询失败
     */
    private String scalar(Connection connection, String sql) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getString(1);
            }
        }
        return null;
    }

    /**
     * 按连接判断是否是 PostgreSQL 系。
     *
     * @param connection 连接
     * @return true / false；元数据读不到时返回 null（结论未知）
     */
    private static Boolean postgresFamily(Connection connection) {
        try {
            String product = connection.getMetaData().getDatabaseProductName();
            if (product == null || product.isBlank()) {
                return null;
            }
            return product.toLowerCase(Locale.ROOT).contains("postgres");
        } catch (SQLException e) {
            log.debug("[cdc-probe] 读取数据库产品名失败，CDC 类型判定未知: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 判断当前账号是否具备 REPLICATION 角色属性。
     *
     * @param connection 连接
     * @return true/false；查不到返回 null
     * @throws SQLException 查询失败
     */
    private Boolean replicationAttribute(Connection connection) throws SQLException {
        String sql = "SELECT rolreplication FROM pg_roles WHERE rolname = current_user";
        try (PreparedStatement ps = connection.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                return rs.getBoolean(1);
            }
        }
        return null;
    }
}
