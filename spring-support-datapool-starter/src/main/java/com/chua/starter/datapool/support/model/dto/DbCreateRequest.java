package com.chua.starter.datapool.support.model.dto;

import com.chua.starter.datapool.support.model.DbConnectionProperties;

/**
 * 统一数据库创建请求。
 *
 * @param name         数据库名
 * @param datasourceId 运行时 DataSource Bean 标识；为空使用默认 Bean
 * @param charset      字符集
 * @param collation    排序规则
 * @param properties   临时数据库账号
 * @author CH
 * @since 4.0.0.51
 */
public record DbCreateRequest(String name, String datasourceId, String charset,
                              String collation, DbConnectionProperties properties) {
}
