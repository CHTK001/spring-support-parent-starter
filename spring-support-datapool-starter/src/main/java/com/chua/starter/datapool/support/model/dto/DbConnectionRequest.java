package com.chua.starter.datapool.support.model.dto;

import com.chua.starter.datapool.support.model.DbConnectionProperties;

/**
 * 数据库接口的 Bean 寻址参数。
 *
 * <p>GET 与 DELETE 优先使用 {@code X-DB-Username} / {@code X-DB-Password}
 * 请求头绑定本次连接的账号覆盖，也兼容 {@code properties.username} /
 * {@code properties.password} 查询参数；POST 接口把同一结构放在请求体中。</p>
 *
 * @param datasourceId 运行时 DataSource Bean 标识；为空使用默认 Bean
 * @param properties   临时数据库账号
 * @author CH
 * @since 4.0.0.51
 */
public record DbConnectionRequest(String datasourceId, DbConnectionProperties properties) {

    /**
     * 规整 Bean 标识。
     */
    public DbConnectionRequest {
        datasourceId = datasourceId == null || datasourceId.isBlank() ? null : datasourceId.trim();
    }
}
