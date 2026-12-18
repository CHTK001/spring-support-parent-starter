package com.chua.starter.captcha.support.configuration;

import com.chua.starter.captcha.support.captcha.ThirdPartyCaptchaProperties;
import com.chua.starter.captcha.support.captcha.ThirdPartyCaptchaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 第三方人机验证装配。
 *
 * <p>依赖即装配：{@link ThirdPartyCaptchaService} 总是注册，是否真正拦截由凭据决定
 * （见 {@link ThirdPartyCaptchaService#isEnabled()}）。没配 {@code plugin.captcha.third-party.provider}
 * 或密钥不全时只是一个恒放行的空服务，不会把登录挡死。</p>
 *
 * <p>服务商实现由 {@code utils-support-captcha-verify-starter} 的 SPI 索引提供，
 * 登录/发信等业务点直接注入本服务做前置校验。</p>
 *
 * @author CH
 * @since 4.0.0
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ThirdPartyCaptchaProperties.class)
public class ThirdPartyCaptchaConfiguration {

    private static final Logger log = LoggerFactory.getLogger(ThirdPartyCaptchaConfiguration.class);

    /**
     * 第三方人机验证服务。
     *
     * @param properties 配置
     * @return 校验服务
     */
    @Bean
    @ConditionalOnMissingBean
    public ThirdPartyCaptchaService thirdPartyCaptchaService(ThirdPartyCaptchaProperties properties) {
        ThirdPartyCaptchaService service = new ThirdPartyCaptchaService(properties);
        if (service.isEnabled()) {
            log.info("[人机验证] 已接入第三方验证码: provider={}, 登录校验={}, 发信校验={}",
                    service.provider(), properties.isVerifyLogin(), properties.isVerifyCodeSend());
        } else if (properties.getProvider() != null && !properties.getProvider().isBlank()) {
            log.warn("[人机验证] 配置了 provider={} 但凭据不完整或服务商未注册，本实例不做第三方校验",
                    properties.getProvider());
        }
        return service;
    }
}
