package com.chua.starter.mail.configuration;

import com.chua.starter.common.support.service.MailService;
import com.chua.starter.mail.JavaMailService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * 在真实邮件发送器装配后提供默认实现，尊重宿主自定义的 MailService。
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration(afterName = "org.springframework.boot.mail.autoconfigure.MailSenderAutoConfiguration")
public class MailAutoConfiguration {

    /**
     * 注册 SMTP 邮件实现。
     * @param sender 已配置的真实邮件发送器
     * @return 邮件服务
     */
    @Bean
    @ConditionalOnBean(JavaMailSender.class)
    @ConditionalOnMissingBean(MailService.class)
    public MailService mailService(JavaMailSender sender) {
        return new JavaMailService(sender);
    }
}
