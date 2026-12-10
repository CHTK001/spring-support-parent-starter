package com.chua.starter.datapool.support.spi.cdc;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 一条 CDC 变更事件（datapool 内部归一化模型）。
 *
 * <p>与数据库原始日志格式解耦：行像已按源表列名解析成 {@code Map<列名, 值>}。
 * 由 Debezium 的 {@code before}/{@code after} 映射得到，消费方不再关心
 * mysql-binlog 的 {@code Serializable[]} 或 PostgreSQL 的 tuple。</p>
 *
 * @param op       操作类型：{@link #OP_INSERT} / {@link #OP_UPDATE} / {@link #OP_DELETE}
 * @param database 来源库名，可为 null
 * @param table    来源表名，可为 null
 * @param before   变更前整行，无则为 null
 * @param after    变更后整行，无则为 null
 * @author CH
 * @since 4.0.0.51
 */
public record CdcChangeEvent(String op, String database, String table,
                             Map<String, Object> before, Map<String, Object> after) {

    /**
     * 插入。
     */
    public static final String OP_INSERT = "INSERT";

    /**
     * 更新。
     */
    public static final String OP_UPDATE = "UPDATE";

    /**
     * 删除。
     */
    public static final String OP_DELETE = "DELETE";

    /**
     * 紧凑构造器：行像防御性拷贝，允许 null 值。
     */
    public CdcChangeEvent {
        before = immutable(before);
        after = immutable(after);
    }

    /**
     * 只读拷贝，允许 null 值。
     *
     * @param source 原始行像
     * @return 只读行像；入参 null 时返回 null
     */
    private static Map<String, Object> immutable(Map<String, Object> source) {
        return source == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(source));
    }
}
