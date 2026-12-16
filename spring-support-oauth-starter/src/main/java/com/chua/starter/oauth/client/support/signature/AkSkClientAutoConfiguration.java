package com.chua.starter.oauth.client.support.signature;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.ClientHttpRequestInterceptor;

/**
 * AK/SK 客户端签名自动配置。
 *
 * <p>{@code plugin.oauth.ak-sk.enabled=true} 时注册签名拦截器；宿主把它加入
 * RestTemplate / WebClient 即可自动签名。未启用时整体不装配。</p>
 *
 * @author CH
 * @since 4.0.0.60
 */
@AutoConfiguration
@ConditionalOnClass(ClientHttpRequestInterceptor.class)
@ConditionalOnProperty(prefix = "plugin.oauth.ak-sk", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AkSkClientProperties.class)
public class AkSkClientAutoConfiguration {

    /**
     * AK/SK 签名拦截器。
     *
     * @param properties 客户端配置
     * @return 拦截器
     */
    @Bean
    public AkSkRequestInterceptor akSkRequestInterceptor(AkSkClientProperties properties) {
        return new AkSkRequestInterceptor(properties);
    }
}
