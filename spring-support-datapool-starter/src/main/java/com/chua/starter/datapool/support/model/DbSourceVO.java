package com.chua.starter.datapool.support.model;

/**
 * 运行时数据源目录项。
 *
 * @param id             运行时 DataSource Bean 标识
 * @param kind           来源类型，当前为 runtime
 * @param dataSourceType 数据源实现类型
 * @param current        是否为当前线程上下文选择的数据源
 * @param defaultSource  是否为运行时默认数据源
 * @author CH
 * @since 4.0.0.51
 */
public record DbSourceVO(String id, String kind, String dataSourceType,
                         boolean current, boolean defaultSource) {
}
