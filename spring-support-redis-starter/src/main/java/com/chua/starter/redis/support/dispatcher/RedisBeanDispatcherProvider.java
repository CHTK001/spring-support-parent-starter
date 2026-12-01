package com.chua.starter.redis.support.dispatcher;

import com.chua.common.support.concurrent.dispatcher.DispatcherConfig;
import com.chua.common.support.spi.annotations.Spi;
import com.chua.redis.support.dispatcher.RedissonDispatcherProvider;
import org.redisson.api.RedissonClient;

import static com.chua.spring.support.configuration.SpringBeanUtils.getApplicationContext;
import static java.util.Objects.requireNonNull;

/**
 * 复用 Spring 容器 RedissonClient 的 Redis 消息分发器 SPI。
 *
 * <p>通过 {@code ServiceProvider.of(DispatcherProvider.class).getNewExtension("redis-bean", config)}
 * 创建实例。存在多个客户端时可追加 Bean 名参数，或者由容器的主 Bean 规则选择。
 * 连接地址、认证与编解码配置完全沿用已有 Bean，不创建第二套客户端；
 * {@link #close()} 仅清理当前分发器的订阅，客户端生命周期仍由 Spring 管理。</p>
 *
 * @author CH
 * @since 4.0.0.51
 * @see <a href="https://docs.spring.io/spring-framework/reference/core/beans/basics.html">Spring Bean 容器</a>
 */
@Spi("redis-bean")
public final class RedisBeanDispatcherProvider extends RedissonDispatcherProvider {

    /**
     * 使用 Spring 按类型选择的 RedissonClient 创建分发器。
     *
     * @param config 分发器配置；连接配置不覆盖已有 Bean
     */
    public RedisBeanDispatcherProvider(DispatcherConfig config) {
        super(requireNonNull(config, "分发器配置不能为空"), getApplicationContext().getBean(RedissonClient.class));
    }

    /**
     * 使用指定名称的 RedissonClient Bean 创建分发器。
     *
     * @param config 分发器配置；连接配置不覆盖已有 Bean
     * @param beanName 容器中的 RedissonClient Bean 名
     */
    public RedisBeanDispatcherProvider(DispatcherConfig config, String beanName) {
        super(requireNonNull(config, "分发器配置不能为空"), resolveClient(beanName));
    }

    /**
     * 通过容器按名称解析客户端，不回落到新建连接或默认分发器。
     *
     * @param beanName 容器中的 RedissonClient Bean 名
     * @return 已有的 RedissonClient Bean
     */
    private static RedissonClient resolveClient(String beanName) {
        requireNonNull(beanName, "RedissonClient Bean 名不能为空");
        if (beanName.isBlank()) {
            throw new IllegalArgumentException("RedissonClient Bean 名不能为空白");
        }
        return getApplicationContext().getBean(beanName, RedissonClient.class);
    }
}
