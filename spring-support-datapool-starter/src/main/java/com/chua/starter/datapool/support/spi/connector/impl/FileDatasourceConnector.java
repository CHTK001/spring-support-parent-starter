package com.chua.starter.datapool.support.spi.connector.impl;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.starter.datapool.support.config.DatapoolProperties;
import com.chua.starter.datapool.support.constants.DatapoolConstants;
import com.chua.starter.datapool.support.entity.MsDatasource;
import com.chua.starter.datapool.support.model.DataSourceVO;
import com.chua.starter.datapool.support.model.DatasourceJdbcInfo;
import com.chua.starter.datapool.support.spi.connector.DatasourceConnector;
import com.chua.starter.datapool.support.support.DatasourceProbeSupport;
import com.chua.starter.datapool.support.support.FileJdbcPathGuard;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.List;

/**
 * 本地表格文件数据源（{@code file}）连接实现：台账 {@code database} 存表格文件路径，
 * 没有主机、端口与服务端进程。
 *
 * <p>本类型不提供 JDBC 连接（表格文件由 {@code FileEngine} 只读查询，见
 * {@code DbConsoleController} 的 file 分支），故 {@code connection} 一律拒绝并说明
 * 该走管理台；探活只看「路径在白名单内、文件存在且可读」，不做 TCP 建链，
 * 也不实际打开解析整表（避免一次测试连接就把大文件载入内存）。</p>
 *
 * <p>优先级：本实现认领 {@code file} 且 order 小于 socket 兜底的 order，使其先于
 * {@code SocketDatasourceConnector} 被命中（registry 按 order 降序逐个问 supports）。
 * 同时 socket 实现本身也会排除 {@code file}，双保险避免被通用 TCP 探活认领。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi(value = "datasource-file", order = 250)
public class FileDatasourceConnector implements DatasourceConnector {

    /**
     * 数据源中心配置：取 {@code fileJdbcAllowedDirs} 白名单追加目录。
     *
     * <p>SPI 实现由框架无参构造后字段注入（见 {@code DatasourceConnector} 约定），
     * 因此必须是字段而不是构造器参数。配置缺失时回落空列表（仅默认根目录）。</p>
     */
    @Autowired(required = false)
    private DatapoolProperties properties;

    @Override
    public String name() {
        return "file";
    }

    @Override
    public boolean supports(String type) {
        return DatapoolConstants.isFileType(type);
    }

    @Override
    public Connection connection(Long datasourceId, MsDatasource row) throws Exception {
        throw new UnsupportedOperationException(
                "表格文件数据源不提供 JDBC 连接，请使用数据库管理台对该数据源执行只读查询");
    }

    @Override
    public Connection newConnection(Long datasourceId, MsDatasource row) throws Exception {
        throw new UnsupportedOperationException(
                "表格文件数据源不提供 JDBC 连接，请使用数据库管理台对该数据源执行只读查询");
    }

    @Override
    public DatasourceProbeSupport.ProbeOutcome probe(Long datasourceId, MsDatasource row, DataSourceVO view,
                                                     String host, Integer port, int timeoutMs) {
        long start = System.nanoTime();
        String path = row != null ? row.getDatasourceDatabase()
                : (view == null ? null : view.database());
        if (path == null || path.isBlank()) {
            return new DatasourceProbeSupport.ProbeOutcome(false, null, null,
                    "未填写表格文件路径", null);
        }
        String trimmed = path.trim();
        // 路径白名单在保存时已拦，这里再拦一遍：台账可被直改库绕过保存校验，
        // 探活/查询若不复检就等于白名单形同虚设。追加目录与保存校验同源
        // （DatapoolProperties.fileJdbcAllowedDirs），避免「存得下、测不过」。
        List<String> extra = properties == null || properties.getFileJdbcAllowedDirs() == null
                ? List.of() : properties.getFileJdbcAllowedDirs();
        String pathError = FileJdbcPathGuard.tableFilePathError(trimmed, extra);
        if (pathError != null) {
            return new DatasourceProbeSupport.ProbeOutcome(false, null, null, pathError, null);
        }
        Path target = Path.of(trimmed);
        if (!Files.isRegularFile(target)) {
            return new DatasourceProbeSupport.ProbeOutcome(false, null, null,
                    "表格文件不存在或不是普通文件: " + trimmed, null);
        }
        if (!Files.isReadable(target)) {
            return new DatasourceProbeSupport.ProbeOutcome(false, null, null,
                    "表格文件不可读: " + trimmed, null);
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000L;
        File file = target.toFile();
        String ext = file.getName();
        int dot = ext.lastIndexOf('.');
        String version = dot >= 0 && dot + 1 < ext.length() ? ext.substring(dot + 1).toLowerCase(java.util.Locale.ROOT) : "";
        return new DatasourceProbeSupport.ProbeOutcome(true, elapsedMs, elapsedMs,
                "文件存在且可读", null, null, version.isEmpty() ? null : version);
    }

    @Override
    public DatasourceJdbcInfo jdbcInfo(Long datasourceId, MsDatasource row) {
        throw new UnsupportedOperationException(
                "表格文件数据源没有 JDBC 连接串，请使用数据库管理台查询");
    }
}
