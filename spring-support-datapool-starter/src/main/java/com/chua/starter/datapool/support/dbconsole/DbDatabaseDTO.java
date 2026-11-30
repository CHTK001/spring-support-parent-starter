package com.chua.starter.datapool.support.dbconsole;

import com.chua.starter.datapool.support.model.DbConnectionProperties;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 数据库创建请求
 *
 * @param name         数据库名
 * @param datasourceId 数据源 ID，为空或 0 表示使用默认主数据源
 * @param charset      字符集，可为空（非 MySQL 内核会忽略）
 * @param collation    排序规则，可为空（非 MySQL 内核会忽略）
 * @param beanId       运行时 DataSource Bean 标识
 * @param properties   本次连接的临时数据库账号
 * @author CH
 * @since 4.0.0.42
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DbDatabaseDTO(
        String name,
        Long datasourceId,
        String charset,
        String collation,
        String beanId,
        DbConnectionProperties properties
) {
    /**
     * 兼容既有四字段请求。
     *
     * @param name         数据库名
     * @param datasourceId 数据源 ID
     * @param charset      字符集
     * @param collation    排序规则
     */
    public DbDatabaseDTO(String name, Long datasourceId, String charset, String collation) {
        this(name, datasourceId, charset, collation, null, null);
    }

    /**
     * 兼容已有五字段请求。
     *
     * @param name         数据库名
     * @param datasourceId 数据源 ID
     * @param charset      字符集
     * @param collation    排序规则
     * @param properties   临时数据库账号
     */
    public DbDatabaseDTO(String name, Long datasourceId, String charset, String collation,
                         DbConnectionProperties properties) {
        this(name, datasourceId, charset, collation, null, properties);
    }
}
