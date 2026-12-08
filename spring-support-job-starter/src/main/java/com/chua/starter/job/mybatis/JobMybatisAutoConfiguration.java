package com.chua.starter.job.mybatis;

import com.chua.common.support.spi.ServiceProvider;
import com.chua.common.support.utils.StringUtils;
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
import java.util.Locale;

/**
 * 持久化实现先注册，调度核心仅在没有对应契约 Bean 时提供内存实现。
 *
 * @author CH
 * @since 2026-12-01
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

    /**
     * 作业持久化、日志与选主配置。
     */
    private final JobProperties properties;

    /**
     * 显式注册 Mapper，沿用原工厂和已有同类型 Bean 的覆盖语义。
     *
     * @author CH
     * @since 2026-12-01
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
                properties.getCluster().getGroup(), properties.getCache());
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
     * 按明确的配置选择真实租约实现，未知或实例化失败时拒绝回退数据库租约。
     *
     * @param clusterMapper 集群选主行锁 Mapper
     * @return 与配置一致的选主实现
     * @throws IllegalStateException 指定扩展未注册或无法真实实例化
     */
    @Bean
    @ConditionalOnMissingBean
    @org.springframework.context.annotation.Primary
    public com.chua.starter.job.support.cluster.LeaderElectionResolver mysqlLeaderElectionResolver(
            com.chua.starter.job.mybatis.store.ClusterMapper clusterMapper) {
        String resolverKey = properties.getCluster().getResolver();
        // 默认直接构造；带参 SPI 和无参 SPI 的尝试顺序沿用原实现。
        if (StringUtils.isNotBlank(resolverKey)
                && !"mysql".equalsIgnoreCase(resolverKey.trim())
                && !"mybatis".equalsIgnoreCase(resolverKey.trim())) {
            if ("redis".equalsIgnoreCase(resolverKey.trim())) {
                throw new IllegalStateException("作业 Redis 选主需要 spring-data-redis 运行时及唯一的 StringRedisTemplate Bean，"
                        + "不能回退数据库租约: plugin.job.cluster.resolver=redis");
            }
            ServiceProvider<com.chua.starter.job.support.cluster.LeaderElectionResolver> provider =
                    ServiceProvider.of(com.chua.starter.job.support.cluster.LeaderElectionResolver.class);
            var expectedType = provider.listType().get(resolverKey.trim().toUpperCase(Locale.ROOT));
            if (expectedType == null) {
                throw new IllegalStateException("未注册作业选主实现: plugin.job.cluster.resolver=" + resolverKey);
            }
            com.chua.starter.job.support.cluster.LeaderElectionResolver spi = null;
            log.info("[job] 选主扩展已注册键 = {} (请求 resolver={})",
                    provider.getExtensions(), resolverKey);
            try {
                spi = provider.getNewExtension(resolverKey.trim(), clusterMapper);
            } catch (RuntimeException ex) {
                log.debug("[job] 选主扩展带参实例化失败, 试无参 resolver={} cause={}",
                        resolverKey, ex.getMessage());
            }
            if (spi == null || !expectedType.isInstance(spi)) {
                try {
                    spi = provider.getExtension(resolverKey.trim());
                } catch (RuntimeException ex) {
                    log.debug("[job] 选主扩展无参实例化失败 resolver={} cause={}",
                            resolverKey, ex.getMessage());
                }
            }
            if (spi != null && expectedType.isInstance(spi)) {
                log.info("[job] 选主实现经 SPI 切换 resolver={} impl={}",
                        resolverKey, spi.getClass().getSimpleName());
                return spi;
            }
            throw new IllegalStateException("无法装配指定的作业选主实现，拒绝 SPI 默认回退: " + resolverKey);
        }
        return new com.chua.starter.job.mybatis.store.MysqlLeaderElectionResolver(clusterMapper);
    }
}
