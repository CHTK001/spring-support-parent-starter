package com.chua.starter.datapool.support.spi.cdc;

import com.chua.starter.datapool.support.model.DatasourceJdbcInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * 数据同步 CDC 的 Debezium 适配工具。
 *
 * <p>把 datapool 的 JDBC 台账信息翻译成 Debezium 属性、把 {@link DataEnvelope}
 * 翻译成 {@link CdcChangeEvent}、从采集器状态里取出位点。这样
 * {@code SyncTaskServiceImpl} 不直接依赖 Debezium 的类。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public final class DebeziumCdcSupport {

    /**
     * JSON 解析器。
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 工具类。
     */
    private DebeziumCdcSupport() {
    }

    /**
     * 读取源库当前 CDC 位点（首轮引导用）。
     *
     * <p>首轮引导必须先记位点再做全量快照，否则快照期间提交的变更会永久丢失。
     * MySQL 用 {@code SHOW MASTER STATUS}（8.4 起为 {@code SHOW BINARY LOG STATUS}）；
     * PostgreSQL 用 {@code pg_current_wal_lsn()}。其它库返回 null，由调用方给出可读错误。</p>
     *
     * @param connection 源库连接
     * @return 位点串；不支持返回 null
     * @throws SQLException 查询失败
     */
    public static String readPosition(Connection connection) throws SQLException {
        if (connection == null) {
            return null;
        }
        String product = connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT);
        if (product.contains("mysql") || product.contains("mariadb")) {
            SQLException last = null;
            for (String sql : new String[]{"SHOW MASTER STATUS", "SHOW BINARY LOG STATUS"}) {
                try (Statement statement = connection.createStatement();
                     ResultSet rs = statement.executeQuery(sql)) {
                    if (rs.next()) {
                        String file = rs.getString(1);
                        long pos = rs.getLong(2);
                        if (file != null && !file.isBlank()) {
                            return file + ":" + pos;
                        }
                    }
                } catch (SQLException e) {
                    last = e;
                }
            }
            if (last != null) {
                throw last;
            }
            return null;
        }
        if (product.contains("postgres")) {
            try (Statement statement = connection.createStatement();
                 ResultSet rs = statement.executeQuery("SELECT pg_current_wal_lsn()")) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
        return null;
    }

    /**
     * Debezium JSON → 变更事件。
     *
     * @param json Debezium 原始 JSON
     * @return 变更事件；解析失败返回 null
     */
    @SuppressWarnings("unchecked")
    public static CdcChangeEvent toEvent(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            String op = switch (root.path("op").asText("")) {
                case "c" -> CdcChangeEvent.OP_INSERT;
                case "u" -> CdcChangeEvent.OP_UPDATE;
                case "d" -> CdcChangeEvent.OP_DELETE;
                default -> root.path("op").asText("");
            };
            JsonNode source = root.path("source");
            Map<String, Object> before = root.hasNonNull("before")
                    ? MAPPER.convertValue(root.get("before"), Map.class) : null;
            Map<String, Object> after = root.hasNonNull("after")
                    ? MAPPER.convertValue(root.get("after"), Map.class) : null;
            return new CdcChangeEvent(op,
                    source.path("db").asText(null),
                    source.path("table").asText(null),
                    before, after);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 从 JDBC URL 解析主机。
     *
     * @param jdbcUrl JDBC URL
     * @return 主机
     */
    public static String host(String jdbcUrl) {
        return parse(jdbcUrl).host();
    }

    /**
     * 从 JDBC URL 解析端口。
     *
     * @param jdbcUrl JDBC URL
     * @return 端口
     */
    public static int port(String jdbcUrl) {
        return parse(jdbcUrl).port();
    }

    /**
     * 根据 JDBC 信息构建 Debezium 属性。
     *
     * @param info        源库 JDBC 信息
     * @param database    库名，可为空
     * @param table       表名
     * @param listenPath  引擎监听路径 / topic prefix
     * @return Debezium 属性
     */
    public static Properties properties(DatasourceJdbcInfo info, String database, String table, String listenPath) {
        Properties props = new Properties();
        Endpoint endpoint = parse(info == null ? null : info.url());
        String product = endpoint.product();
        props.setProperty("connector.class", connectorOf(product));
        props.setProperty("name", listenPath);
        props.setProperty("topic.prefix", listenPath);
        props.setProperty("database.hostname", endpoint.host());
        props.setProperty("database.port", String.valueOf(endpoint.port()));
        props.setProperty("database.user", info == null || info.username() == null ? "" : info.username());
        props.setProperty("database.password", info == null || info.password() == null ? "" : info.password());
        if (database != null && !database.isBlank()) {
            props.setProperty("database.include.list", database);
        }
        String tableRef = database == null || database.isBlank() ? table : database + "." + table;
        if (tableRef != null && !tableRef.isBlank()) {
            props.setProperty("table.include.list", tableRef);
        }
        // 首轮全量由 datapool 自己快照，这里只同步 schema，避免重复全量
        props.setProperty("snapshot.mode", "schema_only");
        return props;
    }

    /**
     * DataEnvelope → 变更事件。
     *
     * @param envelope 信封
     * @return 变更事件
     */
    @SuppressWarnings("unchecked")
    public static CdcChangeEvent toEvent(DataEnvelope envelope) {
        Map<String, Object> data = envelope == null ? null : envelope.getParsed();
        if (data == null) {
            return null;
        }
        String op = String.valueOf(data.getOrDefault("_cdc_op", ""));
        Object before = data.get("before");
        Object after = data.get("after");
        return new CdcChangeEvent(op,
                data.get("_cdc_db") == null ? null : String.valueOf(data.get("_cdc_db")),
                data.get("_cdc_table") == null ? null : String.valueOf(data.get("_cdc_table")),
                before instanceof Map<?, ?> map ? (Map<String, Object>) map : null,
                after instanceof Map<?, ?> map ? (Map<String, Object>) map : null);
    }

    /**
     * 从采集器状态取位点。
     *
     * <p>Debezium 的 offset 是 {@code Map<ByteBuffer, ByteBuffer>}，value 为 JSON。
     * MySQL 取 {@code file:pos}，PostgreSQL 取 {@code lsn}；解析不到返回 null。</p>
     *
     * @param status 采集器状态
     * @return 位点串，可为 null
     */
    public static String position(Map<String, Object> status) {
        if (status == null) {
            return null;
        }
        Object offset = status.get("offset");
        if (!(offset instanceof Map<?, ?> map)) {
            return null;
        }
        for (Object value : map.values()) {
            String text = bytesText(value);
            if (text == null) {
                continue;
            }
            try {
                Map<?, ?> json = MAPPER.readValue(text, Map.class);
                Object file = json.get("file");
                Object pos = json.get("pos");
                if (file != null && pos != null) {
                    return file + ":" + pos;
                }
                Object lsn = json.get("lsn");
                if (lsn != null) {
                    return String.valueOf(lsn);
                }
            } catch (Exception ignored) {
                // 非 JSON 的 offset（其它 connector）跳过
            }
        }
        return null;
    }

    /**
     * ByteBuffer 转文本。
     *
     * @param value 值
     * @return 文本，非 ByteBuffer 返回 null
     */
    private static String bytesText(Object value) {
        if (!(value instanceof ByteBuffer buffer)) {
            return null;
        }
        byte[] bytes = new byte[buffer.remaining()];
        buffer.duplicate().get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * 解析 JDBC URL。
     *
     * @param jdbcUrl JDBC URL
     * @return 端点
     */
    private static Endpoint parse(String jdbcUrl) {
        String url = jdbcUrl == null ? "" : jdbcUrl.trim();
        String product = "mysql";
        if (url.startsWith("jdbc:")) {
            url = url.substring(5);
        }
        if (url.startsWith("postgresql:")) {
            product = "postgresql";
            url = "postgres://" + url.substring("postgresql://".length());
        } else if (url.startsWith("sqlserver:")) {
            product = "sqlserver";
            url = "sqlserver://" + url.substring("sqlserver://".length());
        } else if (url.startsWith("oracle:")) {
            product = "oracle";
            url = "oracle://" + url.substring("oracle://".length());
        }
        try {
            URI uri = URI.create(url);
            String host = uri.getHost() == null ? "127.0.0.1" : uri.getHost();
            int port = uri.getPort();
            if (port <= 0) {
                port = "postgresql".equals(product) ? 5432 : "mysql".equals(product) ? 3306 : 1433;
            }
            return new Endpoint(product.toLowerCase(Locale.ROOT), host, port);
        } catch (Exception e) {
            return new Endpoint(product, "127.0.0.1", 3306);
        }
    }

    /**
     * 按产品名选 connector。
     *
     * @param product 产品名
     * @return connector 类名
     */
    private static String connectorOf(String product) {
        return switch (product) {
            case "postgresql" -> "io.debezium.connector.postgresql.PostgresqlConnector";
            case "sqlserver" -> "io.debezium.connector.sqlserver.SqlServerConnector";
            case "oracle" -> "io.debezium.connector.oracle.OracleConnector";
            default -> "io.debezium.connector.mysql.MySqlConnector";
        };
    }

    /**
     * JDBC 端点。
     *
     * @param product 产品
     * @param host    主机
     * @param port    端口
     */
    private record Endpoint(String product, String host, int port) {
    }
}
