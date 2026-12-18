package com.chua.starter.captcha.support.configuration;

import com.chua.captcha.verify.CaptchaCodeStore;
import com.chua.captcha.verify.MemoryCaptchaCodeStore;
import com.chua.starter.captcha.support.captcha.CaptchaIssuer;
import com.chua.starter.captcha.support.captcha.LoginVerificationService;
import com.chua.starter.captcha.support.captcha.ThirdPartyCaptchaService;
import com.chua.starter.captcha.support.properties.CaptchaProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 登录验证装配：图形验证码签发、答案存储与统一校验服务。
 *
 * <p>与 {@code plugin.captcha.enable} 解耦：动态口令与第三方人机验证在没有图形验证码端点的应用里
 * 同样要能校验，所以本配置恒装配。答案存储缺省用进程内实现（单实例够用）；
 * 多实例部署由宿主提供 {@link CaptchaCodeStore} Bean 覆盖（如 Redis 实现）。</p>
 *
 * @author CH
 * @since 4.0.0
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CaptchaProperties.class)
public class LoginVerificationConfiguration {

    private static final Logger log = LoggerFactory.getLogger(LoginVerificationConfiguration.class);

    /**
     * 图形验证码答案存储（缺省内存实现）。
     *
     * @return 存储
     */
    @Bean
    @ConditionalOnMissingBean
    public CaptchaCodeStore captchaCodeStore() {
        log.info("[验证码] 使用进程内答案存储；多实例部署请提供共享 CaptchaCodeStore Bean");
        return new MemoryCaptchaCodeStore();
    }

    /**
     * 图形验证码签发器。
     *
     * @param properties 验证码配置
     * @return 签发器
     */
    @Bean
    @ConditionalOnMissingBean
    public CaptchaIssuer captchaIssuer(CaptchaProperties properties) {
        return new CaptchaIssuer(properties);
    }

    /**
     * 登录验证统一服务（图形验证码 / 动态口令 / 第三方人机验证）。
     *
     * @param store       图形验证码答案存储
     * @param thirdParty 第三方人机验证服务（同一工程内恒存在）
     * @return 统一服务
     */
    @Bean
    @ConditionalOnMissingBean
    public LoginVerificationService loginVerificationService(ObjectProvider<CaptchaCodeStore> stores,
                                                             ObjectProvider<ThirdPartyCaptchaService> thirdParty) {
        return new LoginVerificationService(stores, thirdParty.getIfAvailable());
    }
}
