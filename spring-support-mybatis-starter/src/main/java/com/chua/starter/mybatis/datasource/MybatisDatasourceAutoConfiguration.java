package com.chua.starter.mybatis.datasource;

import com.chua.starter.common.support.data.materialized.MaterializedSqlDataSourceRouter;
import com.chua.starter.datasource.configuration.DataSourceTransactionConfiguration;
import com.chua.starter.datasource.configuration.MaterializedRouteAutoConfiguration;
import com.chua.starter.datasource.properties.MaterializedRouteProperties;
import com.chua.starter.datasource.properties.MultiDataSourceSettingProperties;
import com.chua.starter.mybatis.MybatisPlusConfiguration;
import com.chua.starter.mybatis.MybatisRoutingCustomizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;

/**
 * 独立装配 Mapper 数据源切换和物化 SQL 路由，不让基础 ORM 引入数据源实现。
 */
@AutoConfiguration(before = MybatisPlusConfiguration.class,
        after = {DataSourceTransactionConfiguration.class, MaterializedRouteAutoConfiguration.class})
public class MybatisDatasourceAutoConfiguration {

    /**
     * 按原顺序注册物化路由和 Mapper 数据源拦截器。
     *
     * @param materializedSqlRouter 可用的物化 SQL 路由器
     * @param materializedRouteProperties 物化路由开关
     * @param multiDataSourceSettingProperties 多数据源设置
     * @param applicationContext 当前应用上下文
     * @return 由基础 ORM 调用的路由定制器
     */
    @Bean
    @ConditionalOnMissingBean(MybatisRoutingCustomizer.class)
    public MybatisRoutingCustomizer mybatisRoutingCustomizer(
            @Autowired(required = false) MaterializedSqlDataSourceRouter materializedSqlRouter,
            @Autowired(required = false) MaterializedRouteProperties materializedRouteProperties,
            MultiDataSourceSettingProperties multiDataSourceSettingProperties,
            ApplicationContext applicationContext) {
        return configuration -> {
            if (materializedSqlRouter != null && materializedRouteProperties != null && materializedRouteProperties.isEnabled()) {
                configuration.addInterceptor(new MaterializedSqlInterceptor(materializedSqlRouter, materializedRouteProperties));
            }
            configuration.addInterceptor(new MapperDataSourceInterceptor(applicationContext, multiDataSourceSettingProperties));
        };
    }
}
