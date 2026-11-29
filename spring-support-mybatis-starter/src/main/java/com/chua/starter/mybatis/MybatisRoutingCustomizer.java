package com.chua.starter.mybatis;

import org.apache.ibatis.session.Configuration;

/**
 * MyBatis 路由适配入口；基础 ORM 不感知多数据源实现。
 * 在只读拦截器之后、追踪和慢 SQL 拦截器之前调用。
 */
@FunctionalInterface
public interface MybatisRoutingCustomizer {

    /**
     * 注册路由拦截器，按提供方声明的顺序追加。
     *
     * @param configuration 当前 MyBatis 配置
     */
    void customize(Configuration configuration);
}
