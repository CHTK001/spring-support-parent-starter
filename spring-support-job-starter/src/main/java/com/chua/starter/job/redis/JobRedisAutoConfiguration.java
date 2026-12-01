package com.chua.starter.job.redis;

import com.chua.starter.job.support.JobAutoConfiguration;
import com.chua.starter.job.support.JobProperties;
import com.chua.starter.job.support.cluster.LeaderElectionResolver;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * 显式选择 Redis 时先注册租约实现，也支持未安装数据库持久化的宿主。
 */
@AutoConfiguration(before = JobAutoConfiguration.class,
        beforeName = "com.chua.starter.job.mybatis.JobMybatisAutoConfiguration")
@ConditionalOnClass(name = "org.springframework.data.redis.core.StringRedisTemplate")
@ConditionalOnProperty(prefix = JobProperties.PRE, name = "enable", havingValue = "true", matchIfMissing = true)
public class JobRedisAutoConfiguration {

    /**
     * @return 保持原租约和故障语义的 Redis 选主实现
     */
    @Bean
    @ConditionalOnMissingBean(LeaderElectionResolver.class)
    @ConditionalOnProperty(prefix = JobProperties.PRE, name = "cluster.resolver", havingValue = "redis")
    public LeaderElectionResolver redisLeaderElectionResolver() {
        return new RedisLeaderElectionResolver();
    }
}
