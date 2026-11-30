package com.chua.starter.common.support.datasource;

import javax.sql.DataSource;
import java.util.Map;

/**
 * 运行时数据源目录契约。
 *
 * <p>由数据源模块实现，数据池等上层模块通过该契约读取当前进程实际注册的
 * {@link DataSource}，不直接依赖具体注册表实现。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface DataSourceCatalog {

    /**
     * 获取当前运行时注册的全部数据源。
     *
     * @return 数据源名到实例的映射
     */
    Map<String, DataSource> getDataSources();

    /**
     * 按运行时名称获取数据源。
     *
     * @param name 数据源名
     * @return 数据源；不存在返回 null
     */
    DataSource getDataSource(String name);

    /**
     * 获取当前线程上下文选择的数据源名。
     *
     * @return 当前数据源名；未设置返回 null
     */
    String getCurrentDataSourceName();

    /**
     * 获取运行时默认数据源名。
     *
     * @return 默认数据源名；没有可用数据源返回 null
     */
    String getDefaultDataSourceName();
}
