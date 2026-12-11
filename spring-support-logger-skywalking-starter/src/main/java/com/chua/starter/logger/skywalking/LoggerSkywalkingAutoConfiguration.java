package com.chua.starter.logger.skywalking;

import com.chua.skywalking.support.client.SkywalkingSettings;
import com.chua.skywalking.support.config.SkywalkingAutoConfiguration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * 把 {@code plugin.logger.skywalking.*} 写入进程级 SkyWalking 设置。
 *
 * <p>声明在 utils 的 {@link SkywalkingAutoConfiguration} 之后执行，同名项以本模块配置为准；
 * 未配置 {@code url} 时本 Bean 不装配，保持 {@code skywalking.*} 的效果。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@AutoConfiguration(after = SkywalkingAutoConfiguration.class)
@ConditionalOnClass(SkywalkingSettings.class)
@ConditionalOnProperty(prefix = "plugin.logger.skywalking", name = "url")
@EnableConfigurationProperties(LoggerSkywalkingProperties.class)
public class LoggerSkywalkingAutoConfiguration implements InitializingBean {

    private final LoggerSkywalkingProperties properties;

    /**
     * @param properties {@code plugin.logger.skywalking.*} 配置
     */
    public LoggerSkywalkingAutoConfiguration(LoggerSkywalkingProperties properties) {
        this.properties = properties;
    }

    @Override
    public void afterPropertiesSet() {
        SkywalkingSettings.apply(properties.getUrl(), properties.getUsername(), properties.getPassword(),
                properties.getTimeout(), SkywalkingSettings.enabled());
        log.info("[Logger-SkyWalking] OAP 地址（plugin.logger.skywalking.url）: {}", SkywalkingSettings.url());
    }
}
