package com.chua.starter.datasource.configuration;

import com.chua.starter.common.support.datasource.DataSourceCatalog;
import com.chua.starter.datasource.support.DataSourceContextCatalog;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 运行时数据源目录自动配置。
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration
@ConditionalOnClass(DataSourceCatalog.class)
public class DataSourceCatalogAutoConfiguration {

    /**
     * 注册运行时数据源目录。
     *
     * @return 数据源目录
     */
    @Bean
    @ConditionalOnMissingBean
    public DataSourceCatalog dataSourceCatalog() {
        return new DataSourceContextCatalog();
    }
}
