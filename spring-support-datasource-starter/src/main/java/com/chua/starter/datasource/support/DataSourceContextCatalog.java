package com.chua.starter.datasource.support;

import com.chua.starter.common.support.datasource.DataSourceCatalog;

import javax.sql.DataSource;
import java.util.Map;

/**
 * 基于 {@link DataSourceContextSupport} 的运行时数据源目录实现。
 *
 * @author CH
 * @since 4.0.0.51
 */
public class DataSourceContextCatalog implements DataSourceCatalog {

    @Override
    public Map<String, DataSource> getDataSources() {
        return DataSourceContextSupport.getAllDataSources();
    }

    @Override
    public DataSource getDataSource(String name) {
        return name == null || name.isBlank() ? null : DataSourceContextSupport.getDatasource(name.trim());
    }

    @Override
    public String getCurrentDataSourceName() {
        String current = DataSourceContextSupport.getDbType();
        return current == null || current.isBlank() ? null : current;
    }

    @Override
    public String getDefaultDataSourceName() {
        Map<String, DataSource> sources = getDataSources();
        if (sources.containsKey(DataSourceContextSupport.DEFAULT_DATASOURCE)) {
            return DataSourceContextSupport.DEFAULT_DATASOURCE;
        }
        for (String name : DataSourceContextSupport.DATA_SOURCE_ORDER) {
            if (sources.containsKey(name)) {
                return name;
            }
        }
        return sources.keySet().stream().sorted().findFirst().orElse(null);
    }
}
