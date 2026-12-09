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
 * MySQL / MariaDB 的 CDC 可用性探测。
 *
 * <p>基于 binlog 捕获需要同时满足四项条件，缺任一项捕获都会静默丢事件或直接失败：</p>
 * <ol>
 *   <li>{@code log_bin=ON}：没开 binlog 根本没有变更日志可读；</li>
 *   <li>{@code binlog_format=ROW}：STATEMENT/MIXED 记录的是 SQL 语句而非行前后像，
 *       无法还原出列级变更（MIXED 在非确定性语句上仍退化为 STATEMENT）；</li>
 *   <li>{@code binlog_row_image=FULL}：MINIMAL 只记录被改列，UPDATE 的目标侧拿不到
 *       完整主键与其它列，做整行覆盖写会写空；</li>
 *   <li>账号具备 {@code REPLICATION SLAVE} / {@code REPLICATION CLIENT} 权限：
 *       binlog 客户端要以复制身份注册，缺权限在 connect 阶段就被拒。</li>
 * </ol>
 *
 * <p>本实现只读探测，不建立复制连接。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Spi(value = CdcCapabilityProbe.SPI_NAME, order = 100)
public class MysqlCdcCapabilityProbe implements CdcCapabilityProbe {

    /**
     * 接管的数据源类型（小写比较）。
     */
    private static final List<String> TYPES = List.of("mysql", "mariadb", "tidb");

    /**
     * 通用 JDBC 类型：台账里大量 MySQL 连接只登记为 {@code jdbc}，不能因此判成「不支持 CDC」。
     *
     * <p>这类数据源必须用连接本身判断产品，不是 MySQL/MariaDB 时返回 {@code null}，
     * 让注册表继续交给其它探测实现（否则会抢在 PostgreSQL 探测之前给出错误结论）。</p>
     */
    private static final List<String> GENERIC_TYPES = List.of("jdbc", "jdbc-mysql", "mysql-jdbc");

    @Override
    public String name() {
        return "mysql";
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
                // 连不上且只知道「jdbc」，无法判断是哪种库，交给其它探测/兜底文案
                return null;
            }
            return CdcCapability.unavailable(
                    "无法建立连接，CDC 可用性未知",
                    List.of("数据源当前不可连接"),
                    List.of("先在数据源管理中通过「测试连接」，再重试探测"),
                    List.of());
        }
        if (generic) {
            Boolean mysqlFamily = mysqlFamily(connection);
            if (mysqlFamily == null) {
                return null;
            }
            if (!mysqlFamily) {
                return null;
            }
        }

        List<CdcCapability.Check> checks = new ArrayList<>();
        List<String> reasons = new ArrayList<>();
        List<String> hints = new ArrayList<>();

        String logBin;
        String binlogFormat;
        String rowImage;
        try {
            logBin = variable(connection, "log_bin");
            binlogFormat = variable(connection, "binlog_format");
            rowImage = variable(connection, "binlog_row_image");
        } catch (SQLException e) {
            log.warn("[cdc-probe] 读取 MySQL binlog 变量失败: {}", e.getMessage());
            return CdcCapability.unavailable(
                    "读取 binlog 配置失败：" + e.getMessage(),
                    List.of("SHOW VARIABLES 执行失败，可能是账号无权限或连接已失效"),
                    List.of("确认该账号可执行 SHOW VARIABLES，并重新测试连接"),
                    List.of());
        }

        boolean binOn = isOn(logBin);
        checks.add(new CdcCapability.Check("log_bin", binOn, logBin, "ON"));
        if (!binOn) {
            reasons.add("binlog 未开启（log_bin=" + nullToDash(logBin) + "）");
            hints.add("在 my.cnf 的 [mysqld] 开启 log-bin，并设置 server-id，重启后生效");
        }

        boolean rowFormat = "ROW".equalsIgnoreCase(trim(binlogFormat));
        checks.add(new CdcCapability.Check("binlog_format", rowFormat, binlogFormat, "ROW"));
        if (!rowFormat) {
            reasons.add("binlog 格式非 ROW（binlog_format=" + nullToDash(binlogFormat) + "），无法还原行级变更");
            hints.add("设置 binlog-format=ROW（运行期可 SET GLOBAL binlog_format=ROW，已有会话需重连）");
        }

        // binlog_row_image 仅 MySQL 8 有；MariaDB 老版本查询会返回 null，按放行处理
        if (rowImage != null && !rowImage.isBlank()) {
            boolean fullImage = "FULL".equalsIgnoreCase(rowImage.trim());
            checks.add(new CdcCapability.Check("binlog_row_image", fullImage, rowImage, "FULL"));
            if (!fullImage) {
                reasons.add("binlog_row_image=" + rowImage.trim() + "，MINIMAL 只记录被改列，UPDATE 无法还原整行");
                hints.add("设置 binlog_row_image=FULL");
            }
        }

        // 权限检查：SHOW GRANTS 里出现 REPLICATION 相关即可（不细分 SLAVE/CLIENT）
        String grants = "";
        try {
            grants = showGrants(connection);
        } catch (SQLException e) {
            log.debug("[cdc-probe] SHOW GRANTS 失败，跳过权限检查: {}", e.getMessage());
        }
        if (!grants.isBlank()) {
            String upper = grants.toUpperCase(Locale.ROOT);
            boolean repl = upper.contains("REPLICATION SLAVE")
                    || upper.contains("REPLICATION CLIENT")
                    || upper.contains("ALL PRIVILEGES");
            checks.add(new CdcCapability.Check("replication_privilege", repl, repl ? "已具备" : "缺失", "REPLICATION SLAVE"));
            if (!repl) {
                reasons.add("账号缺少 REPLICATION SLAVE / REPLICATION CLIENT 权限，binlog 客户端无法注册");
                hints.add("GRANT REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO '<账号>'@'<host>';");
            }
        }

        if (reasons.isEmpty()) {
            return CdcCapability.available(
                    "mysql-binlog",
                    "binlog 已就绪（ROW + FULL），可用 CDC 实时捕获增删改",
                    checks);
        }
        return CdcCapability.unavailable(
                "当前不支持 CDC：" + reasons.get(0),
                reasons, hints, checks);
    }

    /**
     * 按连接判断是否是 MySQL 系（MySQL / MariaDB）。
     *
     * @param connection 连接
     * @return true / false；元数据读不到时返回 null（结论未知）
     */
    private static Boolean mysqlFamily(Connection connection) {
        try {
            String product = connection.getMetaData().getDatabaseProductName();
            if (product == null || product.isBlank()) {
                return null;
            }
            String normalized = product.toLowerCase(Locale.ROOT);
            return normalized.contains("mysql") || normalized.contains("mariadb");
        } catch (SQLException e) {
            log.debug("[cdc-probe] 读取数据库产品名失败，CDC 类型判定未知: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 读取单个系统变量。
     *
     * @param connection 连接
     * @param name       变量名
     * @return 变量值；不存在返回 null
     * @throws SQLException 查询失败
     */
    private String variable(Connection connection, String name) throws SQLException {
        String sql = "SHOW VARIABLES LIKE ?";
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString(2);
                }
            }
        }
        return null;
    }

    /**
     * 读取当前账号授权语句。
     *
     * @param connection 连接
     * @return 授权语句拼接；失败返回空串
     * @throws SQLException 查询失败
     */
    private String showGrants(Connection connection) throws SQLException {
        StringBuilder sb = new StringBuilder();
        try (PreparedStatement ps = connection.prepareStatement("SHOW GRANTS");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                sb.append(rs.getString(1)).append('\n');
            }
        }
        return sb.toString();
    }

    private static boolean isOn(String value) {
        String v = trim(value);
        if (v == null) {
            return false;
        }
        return "ON".equalsIgnoreCase(v) || "1".equals(v) || "TRUE".equalsIgnoreCase(v);
    }

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    private static String nullToDash(String value) {
        return value == null || value.isBlank() ? "-" : value.trim();
    }
}
