package com.chua.starter.asynctask.support;

import com.chua.asynctask.store.TaskStore;
import com.chua.starter.asynctask.support.store.AsyncTaskMapper;
import com.chua.starter.asynctask.support.store.MybatisTaskStore;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 任务台账的 MyBatis 装配。
 *
 * <p>宿主持有 MyBatis 时默认启用（{@code store.type} 显式写 {@code memory} 可关掉）；
 * 没有 MyBatis 运行时整个配置不装配，引擎回落到内存记录。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@Configuration
@ConditionalOnClass(name = "org.apache.ibatis.session.SqlSessionFactory")
@ConditionalOnProperty(prefix = AsyncTaskProperties.PRE, name = "store-type", havingValue = "mybatis",
        matchIfMissing = true)
public class AsyncTaskMybatisConfiguration {

    /**
     * 台账 Mapper。
     *
     * @param sqlSessionFactory MyBatis 会话工厂
     * @return Mapper 工厂 Bean
     */
    @Bean
    @ConditionalOnMissingBean
    public MapperFactoryBean<AsyncTaskMapper> asyncTaskMapper(SqlSessionFactory sqlSessionFactory) {
        MapperFactoryBean<AsyncTaskMapper> factory = new MapperFactoryBean<>(AsyncTaskMapper.class);
        factory.setSqlSessionFactory(sqlSessionFactory);
        return factory;
    }

    /**
     * 台账实现。
     *
     * @param mapper 台账 Mapper
     * @return 台账
     */
    @Bean
    @ConditionalOnMissingBean(TaskStore.class)
    public TaskStore asyncTaskStore(AsyncTaskMapper mapper) {
        return new MybatisTaskStore(mapper);
    }
}
