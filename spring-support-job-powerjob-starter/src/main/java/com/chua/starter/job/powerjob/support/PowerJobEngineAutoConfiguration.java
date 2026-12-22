package com.chua.starter.job.powerjob.support;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import tech.powerjob.client.ClientConfig;
import tech.powerjob.client.PowerJobClient;
import tech.powerjob.client.common.Protocol;

import java.util.List;

/**
 * PowerJob 调度引擎自动配置。
 *
 * <p>引入本 starter 即具备 PowerJob 引擎实现；只有 {@code plugin.job.engine=powerjob} 时才装配
 * （基座缺省 {@code local}，两者不会同时生效）。连接参数不齐时直接启动失败并给出可读原因——
 * 选择了一个外部引擎却连不上，比静默回落本地更容易被当成「调度坏了」。</p>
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
     * @param properties 引擎配置
     * @return 客户端
     */
    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public PowerJobClient powerJobClient(PowerJobProperties properties) {
        if (!properties.complete()) {
            throw new IllegalStateException("plugin.job.engine=powerjob 但连接配置不全，"
                    + "请设置 " + PowerJobProperties.PRE + ".address-list / app-name / password");
        }
        List<String> addresses = properties.normalizedAddresses();
        ClientConfig config = new ClientConfig()
                .setAddressList(addresses)
                .setAppName(properties.getAppName().trim())
                .setPassword(properties.getPassword())
                .setProtocol(Protocol.HTTP)
                .setConnectionTimeout(properties.getConnectionTimeoutMs())
                .setReadTimeout(properties.getReadTimeoutMs())
                .setWriteTimeout(properties.getWriteTimeoutMs());
        log.info("[job-powerjob] 初始化 PowerJob 客户端 appName={} addresses={}",
                properties.getAppName(), addresses);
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
