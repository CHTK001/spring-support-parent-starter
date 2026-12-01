package com.chua.starter.job.mybatis;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.starter.job.support.JobAutoConfiguration;
import com.chua.starter.job.support.JobProperties;
import com.chua.starter.job.support.dispatch.JobRepository;
import com.chua.starter.job.support.log.AsyncLogWriter;
import com.chua.starter.job.support.log.FileJobLogSink;
import com.chua.starter.job.support.log.JobLogRepository;
import com.chua.starter.job.support.log.JobLogSink;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * 持久化实现先注册，调度核心仅在没有对应契约 Bean 时提供内存实现。
 */
@Slf4j
@AutoConfiguration(before = JobAutoConfiguration.class)
@EnableConfigurationProperties(JobProperties.class)
@ConditionalOnClass(name = "org.mybatis.spring.SqlSessionFactoryBean")
@ConditionalOnProperty(prefix = JobProperties.PRE, name = "enable", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class JobMybatisAutoConfiguration {

    /**
     * 本扩展持有的作业 Mapper 包，不要求宿主补充扫描配置。
     */
    public static final String MAPPER_PACKAGE = "com.chua.starter.job.mybatis.store";

    private final JobProperties properties;

    /**
     * 显式注册 Mapper，沿用原工厂和已有同类型 Bean 的覆盖语义。
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "com.baomidou.mybatisplus.core.mapper.BaseMapper")
    static class JobStoreMapperConfiguration {

        /**
         * @param sqlSessionFactory MyBatis 会话工厂
         * @return 作业映射器工厂
         */
        @Bean
        @ConditionalOnMissingBean(com.chua.starter.job.mybatis.store.JobMapper.class)
        org.mybatis.spring.mapper.MapperFactoryBean<com.chua.starter.job.mybatis.store.JobMapper> jobMapper(
                org.apache.ibatis.session.SqlSessionFactory sqlSessionFactory) {
            var factory = new org.mybatis.spring.mapper.MapperFactoryBean<>(com.chua.starter.job.mybatis.store.JobMapper.class);
            factory.setSqlSessionFactory(sqlSessionFactory);
            return factory;
        }

        /**
         * @param sqlSessionFactory MyBatis 会话工厂
         * @return 执行日志映射器工厂
         */
        @Bean
        @ConditionalOnMissingBean(com.chua.starter.job.mybatis.store.JobLogMapper.class)
        org.mybatis.spring.mapper.MapperFactoryBean<com.chua.starter.job.mybatis.store.JobLogMapper> jobLogMapper(
                org.apache.ibatis.session.SqlSessionFactory sqlSessionFactory) {
            var factory = new org.mybatis.spring.mapper.MapperFactoryBean<>(com.chua.starter.job.mybatis.store.JobLogMapper.class);
            factory.setSqlSessionFactory(sqlSessionFactory);
            return factory;
        }

        /**
         * @param sqlSessionFactory MyBatis 会话工厂
         * @return 集群选主映射器工厂
         */
        @Bean
        @ConditionalOnMissingBean(com.chua.starter.job.mybatis.store.ClusterMapper.class)
        org.mybatis.spring.mapper.MapperFactoryBean<com.chua.starter.job.mybatis.store.ClusterMapper> clusterMapper(
                org.apache.ibatis.session.SqlSessionFactory sqlSessionFactory) {
            var factory = new org.mybatis.spring.mapper.MapperFactoryBean<>(com.chua.starter.job.mybatis.store.ClusterMapper.class);
            factory.setSqlSessionFactory(sqlSessionFactory);
            return factory;
        }
    }

    /**
     * @param jobLogMapper 日志映射器
     * @param jobMapperProvider 作业映射器提供者
     * @return 持久化日志查询
     */
    @Bean
    @ConditionalOnMissingBean
    @org.springframework.context.annotation.Primary
    public JobLogRepository mybatisJobLogRepository(
            com.chua.starter.job.mybatis.store.JobLogMapper jobLogMapper,
            org.springframework.beans.factory.ObjectProvider<com.chua.starter.job.mybatis.store.JobMapper> jobMapperProvider) {
        return new com.chua.starter.job.mybatis.store.MybatisJobLogRepository(jobLogMapper,
                jobMapperProvider.getIfAvailable());
    }

    /**
     * @param jobMapper 作业映射器
     * @return 持久化任务仓库
     */
    @Bean
    @ConditionalOnMissingBean
    @org.springframework.context.annotation.Primary
    public JobRepository mybatisJobRepository(com.chua.starter.job.mybatis.store.JobMapper jobMapper) {
        // 留空分组落到本节点的 cluster.group：Leader 只扫同组任务，落 default 会"登记成功但永不派发"
        return new com.chua.starter.job.mybatis.store.MybatisJobRepository(jobMapper,
                properties.getCluster().getGroup());
    }

    /**
     * @param jobLogMapper 日志映射器
     * @param jobMapperProvider 作业映射器提供者
     * @param jobNodeId 本节点标识
     * @return 保持原文件组合和异步开关语义的持久化日志落点
     */
    @Bean
    @ConditionalOnMissingBean
    @org.springframework.context.annotation.Primary
    public JobLogSink mybatisJobLogSink(com.chua.starter.job.mybatis.store.JobLogMapper jobLogMapper,
                                        org.springframework.beans.factory.ObjectProvider<com.chua.starter.job.mybatis.store.JobMapper> jobMapperProvider,
                                        String jobNodeId) {
        List<JobLogSink> sinks = new ArrayList<>(2);
        com.chua.starter.job.mybatis.store.MybatisJobLogSink dbSink =
                new com.chua.starter.job.mybatis.store.MybatisJobLogSink(jobLogMapper,
                        jobMapperProvider.getIfAvailable(), properties.getLog().isEnabled(), jobNodeId);
        sinks.add(dbSink);
        if (properties.getLog().isEnabled()) {
            FileJobLogSink fileSink = new FileJobLogSink(properties.getLog().getBasePath());
            sinks.add(fileSink);
            log.info("[job] 文件日志已启用 basePath={}", properties.getLog().getBasePath());
        }
        if (sinks.size() == 1) {
            if (properties.getLog().isAsync()) {
                AsyncLogWriter async = new AsyncLogWriter(sinks, properties.getLog().getQueueSize(), "job-async-log-writer");
                log.info("[job] 异步日志已启用 queueSize={}", properties.getLog().getQueueSize());
                return async;
            }
            return dbSink;
        }
        AsyncLogWriter async = new AsyncLogWriter(sinks, properties.getLog().getQueueSize(), "job-async-log-writer");
        log.info("[job] 组合日志已启用 (DB+File) async={} queueSize={}",
                properties.getLog().isAsync(), properties.getLog().getQueueSize());
        return async;
    }

    /**
     * @param clusterMapper 集群选主行锁 Mapper
     * @return 按原 SPI 选择与数据库兜底顺序取得的选主实现
     */
    @Bean
    @ConditionalOnMissingBean
    @org.springframework.context.annotation.Primary
    public com.chua.starter.job.support.cluster.LeaderElectionResolver mysqlLeaderElectionResolver(
            com.chua.starter.job.mybatis.store.ClusterMapper clusterMapper) {
        String resolverKey = properties.getCluster().getResolver();
        // 默认直接构造；带参 SPI 和无参 SPI 的尝试顺序沿用原实现。
        if (resolverKey != null && !resolverKey.isBlank()
                && !"mysql".equalsIgnoreCase(resolverKey.trim())
                && !"mybatis".equalsIgnoreCase(resolverKey.trim())) {
            ServiceProvider<com.chua.starter.job.support.cluster.LeaderElectionResolver> provider =
                    ServiceProvider.of(com.chua.starter.job.support.cluster.LeaderElectionResolver.class);
            com.chua.starter.job.support.cluster.LeaderElectionResolver spi = null;
            log.info("[job] 选主扩展已注册键 = {} (请求 resolver={})",
                    provider.getExtensions(), resolverKey);
            try {
                spi = provider.getNewExtension(resolverKey.trim(), clusterMapper);
            } catch (RuntimeException ex) {
                log.debug("[job] 选主扩展带参实例化失败, 试无参 resolver={} cause={}",
                        resolverKey, ex.getMessage());
            }
            if (spi == null) {
                try {
                    spi = provider.getExtension(resolverKey.trim());
                } catch (RuntimeException ex) {
                    log.debug("[job] 选主扩展无参实例化失败 resolver={} cause={}",
                            resolverKey, ex.getMessage());
                }
            }
            if (spi != null) {
                log.info("[job] 选主实现经 SPI 切换 resolver={} impl={}",
                        resolverKey, spi.getClass().getSimpleName());
                return spi;
            }
            log.warn("[job] 未注册该选主实现, 回落数据库实现 resolver={}", resolverKey);
        }
        return new com.chua.starter.job.mybatis.store.MysqlLeaderElectionResolver(clusterMapper);
    }
}
