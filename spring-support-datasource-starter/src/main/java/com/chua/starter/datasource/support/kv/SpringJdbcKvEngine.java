package com.chua.starter.datasource.support.kv;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.datasource.support.kv.JdbcKvEngine;
import com.chua.spring.support.configuration.SpringBeanUtils;

import javax.sql.DataSource;

/**
 * Spring 宿主数据源版 JDBC KV 引擎：SPI 名 {@code bean-jdbc}。
 *
 * <p>与 utils 层 {@code jdbc}（{@code JdbcKvEngine}，需调用方传 {@link DataSource}）的分工：
 * 本类无参构造从 Spring 容器按类型自取 {@link DataSource}，供
 * {@code ServiceProvider.of(KvEngine.class).getExtension("bean-jdbc")} 直接取用；
 * 宿主只有单一主数据源时即可用，无需自己装配。</p>
 *
 * <p>多数据源宿主不要依赖按类型取 Bean（存在多个 {@code DataSource} 时会抛
 * {@code NoUniqueBeanDefinitionException}），请改用 {@code new JdbcKvEngine(dataSource)}
 * 显式指定。</p>
 *
 * <p>上下文未初始化或没有 {@code DataSource} Bean 时构造抛
 * {@link IllegalStateException} 给出可读原因，不做隐式降级；表结构在首次读写时按
 * {@code JdbcKvEngine} 既有口径惰性创建。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("bean-jdbc")
public class SpringJdbcKvEngine extends JdbcKvEngine {

    /**
     * 指定数据源构造（编程装配，与 {@link JdbcKvEngine} 同口径）。
     *
     * @param dataSource 宿主数据源
     */
    public SpringJdbcKvEngine(DataSource dataSource) {
        super(dataSource);
    }

    /**
     * SPI 无参构造：从 Spring 容器自取 {@link DataSource}。
     */
    public SpringJdbcKvEngine() {
        this(requireDataSource());
    }

    /** 从 Spring 容器取 {@link DataSource}；缺失或非唯一时显式失败并说明原因。 */
    private static DataSource requireDataSource() {
        DataSource dataSource;
        try {
            dataSource = SpringBeanUtils.getBean(DataSource.class);
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "bean-jdbc KvEngine 无法从 Spring 容器取 DataSource（可能未初始化或存在多个候选，"
                            + "多数据源请改用 new JdbcKvEngine(dataSource) 显式指定）: " + e.getMessage(), e);
        }
        if (dataSource == null) {
            throw new IllegalStateException(
                    "bean-jdbc KvEngine 需要 Spring 容器中存在 DataSource Bean");
        }
        return dataSource;
    }
}
