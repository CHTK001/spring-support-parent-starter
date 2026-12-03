package com.chua.starter.datapool.support.backup;

import com.chua.common.support.task.backup.DatabaseProducts;
import com.chua.common.support.task.backup.DatabaseToolConfig;
import com.chua.common.support.task.backup.NativeCommandRunner;

import java.util.List;

/**
 * 目标数据库的备份能力快照。
 *
 * <p>前端据此只展示后端真正支持的目标与模式；原生命令是否可用只作为“能否走原生”的
 * 提示，JDBC 兜底始终保留。文件型数据库（H2/SQLite）的数据库级备份是文件/脚本快照，
 * 表级备份仍走 JDBC；SQLite 的快照文件没有 JDBC 恢复路径，恢复能力标 false。</p>
 *
 * @param product            数据库族
 * @param databaseBackupModes 数据库级备份模式：native / file / jdbc
 * @param tableBackupModes   表级备份模式：native / jdbc
 * @param toolAvailable      原生客户端工具是否已安装
 * @param restoreSupported   是否支持恢复
 * @param note               能力说明
 * @author CH
 * @since 2026/12/02
 */
public record BackupCapability(String product,
                               List<String> databaseBackupModes,
                               List<String> tableBackupModes,
                               boolean toolAvailable,
                               boolean restoreSupported,
                               String note) {

    /**
     * 按 JDBC URL 检查当前主机上的备份能力。
     *
     * @param jdbcUrl JDBC 连接串（可为 null）
     * @return 能力快照
     */
    public static BackupCapability inspect(String jdbcUrl) {
        return inspect(jdbcUrl, null);
    }

    /**
     * 按 JDBC URL 与工具目录检查备份能力。
     *
     * @param jdbcUrl    JDBC 连接串（可为 null）
     * @param toolConfig 该数据库族的客户端工具配置，可为 null
     * @return 能力快照
     */
    public static BackupCapability inspect(String jdbcUrl, DatabaseToolConfig toolConfig) {
        String product = DatabaseProducts.detect(jdbcUrl);
        boolean toolAvailable = switch (product) {
            case "mysql" -> NativeCommandRunner.locate("mysqldump", toolConfig) != null;
            case "postgresql" -> NativeCommandRunner.locate("pg_dump", toolConfig) != null;
            case "sqlserver" -> NativeCommandRunner.locate("sqlcmd", toolConfig) != null;
            case "h2", "sqlite" -> true;
            default -> false;
        };
        List<String> databaseModes = switch (product) {
            case "mysql", "postgresql" -> toolAvailable
                    ? List.of("native", "jdbc") : List.of("jdbc");
            case "sqlserver" -> toolAvailable
                    ? List.of("native", "jdbc") : List.of("jdbc");
            case "h2", "sqlite" -> List.of("file", "jdbc");
            default -> List.of("jdbc");
        };
        List<String> tableModes = switch (product) {
            case "mysql", "postgresql" -> toolAvailable
                    ? List.of("native", "jdbc") : List.of("jdbc");
            default -> List.of("jdbc");
        };
        boolean restoreSupported = !"sqlite".equals(product);
        String note = switch (product) {
            case "mysql", "postgresql" -> toolAvailable
                    ? "原生工具可用，失败自动回落 JDBC" : "未检测到原生客户端，使用 JDBC 兜底";
            case "sqlserver" -> toolAvailable
                    ? "原生仅支持同机 SQL Server，远程/失败自动回落 JDBC；表级走 JDBC，.bak 暂不支持平台恢复"
                    : "未检测到 sqlcmd，使用 JDBC 兜底";
            case "oracle" -> "Oracle expdp 写在数据库服务器，当前统一走 JDBC 兜底";
            case "h2" -> "文件型数据库，数据库级使用 SCRIPT 快照，表级走 JDBC";
            case "sqlite" -> "文件型数据库，数据库级使用 VACUUM INTO 快照，表级走 JDBC；暂不支持恢复";
            default -> "仅支持 JDBC 逻辑备份";
        };
        return new BackupCapability(product, databaseModes, tableModes, toolAvailable, restoreSupported, note);
    }
}
