package com.chua.starter.datapool.support.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * MongoDB 文档写请求。
 *
 * <p>{@code action} 取值 {@code insert}/{@code update}/{@code delete} 时必须给出集合名；
 * {@code createCollection}/{@code dropCollection} 同样需要集合名；
 * {@code dropDatabase} 只用库名。更新与删除必须带文档 {@code id}，
 * 插入与更新的文档内容以 JSON 字符串传入 {@code document}。</p>
 *
 * @param datasourceId 数据源 ID，非空时按库中配置取连接目标
 * @param action       操作类型：createCollection/insert/update/delete/dropCollection/dropDatabase
 * @param database     逻辑库名，为空用数据源默认库
 * @param collection   集合名
 * @param id           文档 ID（ObjectId 十六进制串，或字符串主键）
 * @param document     文档内容（JSON 字符串）
 * @author CH
 * @since 4.0.0.51
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MongoWriteDTO(
        Long datasourceId,
        String action,
        String database,
        String collection,
        String id,
        String document
) {
}