package com.chua.starter.job.powerjob.support;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import tech.powerjob.client.ClientConfig;
import tech.powerjob.client.PowerJobClient;
import tech.powerjob.client.common.Protocol;

import java.util.List;

/**
 * PowerJob 调度引擎自动配置。
 *
 * <p>引入本 starter 即具备 PowerJob 引擎实现；只有 {@code plugin.job.engine=powerjob} 时才装配
 * （基座缺省 {@code local}，两者不会同时生效）。连接参数均有开箱默认值，指向本机 PowerJob Server
 * 内置应用；生产环境请显式配置 {@code plugin.job.powerjob.password} 与地址。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@AutoConfiguration
@ConditionalOnClass(PowerJobClient.class)
@ConditionalOnProperty(prefix = "plugin.job", name = "engine", havingValue = PowerJobEngineAdapter.NAME)
@EnableConfigurationProperties(PowerJobProperties.class)
public class PowerJobEngineAutoConfiguration {

    /**
     * PowerJob OpenAPI 客户端。
     *
     * <p>首次调用时用 {@code appName + password} 换 {@code appId} 并缓存；地址列表可填多个，
     * 客户端侧自行负载。</p>
     *
     * @param properties  引擎配置
     * @param environment Spring 环境（解析 spring.application.name）
     * @return 客户端
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public PowerJobClient powerJobClient(PowerJobProperties properties, Environment environment) {
        List<String> addresses = properties.normalizedAddresses();
        String appName = properties.resolveAppName(environment);
        String password = properties.resolvePassword();
        Protocol protocol = properties.resolveProtocol();
        ClientConfig config = new ClientConfig()
                .setAddressList(addresses)
                .setAppName(appName)
                .setPassword(password)
                .setProtocol(protocol)
                .setConnectionTimeout(properties.getConnectionTimeoutMs())
                .setReadTimeout(properties.getReadTimeoutMs())
                .setWriteTimeout(properties.getWriteTimeoutMs());
        log.info("[job-powerjob] 初始化 PowerJob 客户端 appName={} protocol={} addresses={}",
                appName, protocol, addresses);
        return new PowerJobClient(config);
    }

    /**
     * PowerJob 引擎适配器（基座经 {@code plugin.job.engine} 选中本实现）。
     *
     * @param client     PowerJob 客户端
     * @param properties 引擎配置
     * @return 引擎适配器
     */
    @Bean
    @ConditionalOnMissingBean(name = "powerJobEngine")
    public PowerJobEngineAdapter powerJobEngine(PowerJobClient client, PowerJobProperties properties) {
        return new PowerJobEngineAdapter(client, properties);
    }
}
