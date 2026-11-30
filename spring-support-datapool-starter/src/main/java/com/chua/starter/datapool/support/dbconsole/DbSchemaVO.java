package com.chua.starter.datapool.support.dbconsole;

import com.chua.common.support.lang.document.TableData;

import java.util.List;

/**
 * 数据库结构查询结果。
 *
 * <p>刻意不带 JDBC URL，避免连接串中的敏感查询参数随结构接口下发。</p>
 *
 * @param databaseName   数据库名
 * @param productName    数据库产品名
 * @param productVersion 数据库版本
 * @param tables         表结构
 * @author CH
 * @since 4.0.0.51
 */
public record DbSchemaVO(String databaseName, String productName, String productVersion,
                         List<TableData> tables) {

    /**
     * 紧凑构造器对表列表做防御性拷贝。
     */
    public DbSchemaVO {
        tables = tables == null ? List.of() : List.copyOf(tables);
    }
}
