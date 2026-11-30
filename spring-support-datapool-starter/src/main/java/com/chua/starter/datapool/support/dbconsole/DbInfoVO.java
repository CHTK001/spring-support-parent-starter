package com.chua.starter.datapool.support.dbconsole;

/**
 * 数据库基本信息。
 *
 * @param databaseName   数据库名
 * @param productName    数据库产品名
 * @param productVersion 数据库版本
 * @param driverName     JDBC 驱动名
 * @param catalog        当前 catalog
 * @param schema         当前 schema
 * @param tableCount     表数量
 * @param viewCount      视图数量
 * @author CH
 * @since 4.0.0.51
 */
public record DbInfoVO(String databaseName, String productName, String productVersion,
                       String driverName, String catalog, String schema,
                       long tableCount, long viewCount) {
}
