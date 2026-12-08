package com.chua.starter.job.redis;

import com.chua.starter.job.support.JobAutoConfiguration;
import com.chua.starter.job.support.JobProperties;
import com.chua.starter.job.support.cluster.LeaderElectionResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 显式选择 Redis 时先注册租约实现，也支持未安装数据库持久化的宿主。
 *
 * @author CH
 * @since 2026-12-01
 */
@AutoConfiguration(before = JobAutoConfiguration.class,
        beforeName = "com.chua.starter.job.mybatis.JobMybatisAutoConfiguration")
@ConditionalOnClass(name = "org.springframework.data.redis.core.StringRedisTemplate")
@ConditionalOnProperty(prefix = JobProperties.PRE, name = "enable", havingValue = "true", matchIfMissing = true)
public class JobRedisAutoConfiguration {

    /**
     * 使用宿主唯一的真实模板装配 Redis 租约，不新建或关闭宿主连接。
     *
     * @param templateProvider 宿主 Redis 模板提供者
     * @return 保持原租约和故障语义的 Redis 选主实现
     * @throws IllegalStateException 缺少模板或存在无法确定的多个模板
     */
    @Bean
    @ConditionalOnMissingBean(LeaderElectionResolver.class)
    @ConditionalOnProperty(prefix = JobProperties.PRE, name = "cluster.resolver", havingValue = "redis")
    public LeaderElectionResolver redisLeaderElectionResolver(ObjectProvider<StringRedisTemplate> templateProvider) {
        var templates = templateProvider.stream().limit(2L).toList();
        if (templates.size() != 1) {
            throw new IllegalStateException("作业 Redis 选主必须提供唯一的 StringRedisTemplate Bean，实际数量="
                    + templates.size() + ": plugin.job.cluster.resolver=redis");
        }
        return new RedisLeaderElectionResolver(templates.getFirst());
    }
}
