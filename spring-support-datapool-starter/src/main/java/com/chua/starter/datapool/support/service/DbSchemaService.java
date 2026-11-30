package com.chua.starter.datapool.support.service;

import com.chua.common.support.lang.document.DocumentConfig;
import com.chua.common.support.lang.document.DocumentData;
import com.chua.common.support.lang.document.DocumentParser;
import com.chua.starter.datapool.support.model.DbConnectionProperties;
import com.chua.starter.datapool.support.support.JdbcDialectSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.SQLFeatureNotSupportedException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 数据库结构采集服务。
 *
 * <p>结构采集只复用 utils 层既有 {@code DocumentParser("database")}，
 * 本服务负责按数据源契约取连接、限定目标库并管理连接生命周期。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Service
@RequiredArgsConstructor
public class DbSchemaService {

    /**
     * 数据源连接服务。
     */
    private final DatasourceService datasourceService;

    /**
     * 采集目标库结构。
     *
     * @param datasourceId 数据源 ID，null/0 表示应用主库
     * @param database     目标库名
     * @param properties   临时数据库账号
     * @return 数据库结构
     * @throws Exception 建连或结构采集失败
     */
    public DocumentData schema(Long datasourceId, String database,
                               DbConnectionProperties properties) throws Exception {
        return schema(datasourceId, null, database, properties);
    }

    /**
     * 按运行时数据源名或台账 ID 采集目标库结构。
     *
     * @param datasourceId 台账 ID
     * @param datasource   运行时数据源名
     * @param database     目标库名
     * @param properties   临时数据库账号
     * @return 数据库结构
     * @throws Exception 建连或结构采集失败
     */
    public DocumentData schema(Long datasourceId, String datasource, String database,
                               DbConnectionProperties properties) throws Exception {
        DocumentParser parser = DocumentParser.create("database");
        if (parser == null) {
            throw new IllegalStateException("当前实例未装配数据库结构采集器");
        }
        try (Connection connection = datasourceService.newConnection(datasourceId, datasource, properties)) {
            Map<String, Object> options = new LinkedHashMap<>();
            options.put("connection", connection);
            String target = database == null ? null : database.trim();
            if (JdbcDialectSupport.isMysqlFamily(connection)) {
                if (target != null && !target.isBlank()) {
                    options.put("catalog", target);
                }
            } else {
                if (target == null || target.isBlank()) {
                    try {
                        target = connection.getSchema();
                    } catch (SQLFeatureNotSupportedException ignored) {
                        // 驱动没有 schema 概念时沿用 catalog 范围。
                    }
                }
                if (target != null && !target.isBlank()) {
                    options.put("schemas", target);
                }
            }
            return parser.parse(DocumentConfig.builder().type("database").options(options).build());
        }
    }
}
