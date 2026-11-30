package com.chua.starter.datapool.support.dbconsole;

import java.util.List;
import java.util.Map;

/**
 * 表结构聚合结果。
 *
 * @param tableName   表名
 * @param type        表类型
 * @param remark      表注释
 * @param ddl         建表语句
 * @param columns     列定义
 * @param indexes     索引
 * @param foreignKeys 外键
 * @author CH
 * @since 4.0.0.51
 */
public record DbTableDetailVO(String tableName, String type, String remark, String ddl,
                              List<DbColumnVO> columns, List<Map<String, Object>> indexes,
                              List<Map<String, Object>> foreignKeys) {

    /**
     * 对集合组件做防御性拷贝。
     */
    public DbTableDetailVO {
        columns = columns == null ? List.of() : List.copyOf(columns);
        indexes = indexes == null ? List.of() : List.copyOf(indexes);
        foreignKeys = foreignKeys == null ? List.of() : List.copyOf(foreignKeys);
    }
}
