package com.chua.starter.datapool.support.model.dto;

import com.chua.starter.datapool.support.model.DbConnectionProperties;

import java.util.Map;

/**
 * 统一 SQL 执行请求。
 *
 * @param sql          SQL 语句或脚本
 * @param datasourceId 运行时 DataSource Bean 标识；为空使用默认 Bean
 * @param stopOnError  批量执行遇错是否停止
 * @param params       SQL 占位符参数
 * @param properties   临时数据库账号
 * @author CH
 * @since 4.0.0.51
 */
public record DbSqlRequest(String sql, String datasourceId, Boolean stopOnError,
                           Map<String, Object> params, DbConnectionProperties properties) {
}
