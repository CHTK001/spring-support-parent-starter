package com.chua.starter.mail;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.common.support.service.MailService;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 基于 JavaMailSender 的真实 SMTP 邮件实现。
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RequiredArgsConstructor
public class JavaMailService implements MailService {

    /** 由宿主配置或 Boot 邮件自动配置提供的发送器。 */
    private final JavaMailSender mailSender;

    /** {@inheritDoc} */
    @Override
    public ReturnResult<Void> sendSimpleMail(String to, String subject, String content) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            String from = System.getProperty("spring.mail.from", "no-reply@example.com");
            message.setFrom(from);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(content);
            mailSender.send(message);
            log.info("[mail] 简单邮件发送成功: {} -> {}，主题: {}", to, from, subject);
            return ReturnResult.ok();
        } catch (Exception e) {
            log.error("[mail] 简单邮件发送失败: {}", e.getMessage(), e);
            return ReturnResult.error(e.getMessage());
        }
    }

    /** {@inheritDoc} */
    @Override
    public ReturnResult<Void> sendHtmlMail(String to, String subject, String content, List<String> files) {
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
            String from = System.getProperty("spring.mail.from", "no-reply@example.com");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(content, true);
            if (CollectionUtils.isNotEmpty(files)) {
                for (String filePath : files) {
                    helper.addAttachment(filePath, new java.io.File(filePath));
                }
            }
            mailSender.send(mimeMessage);
            log.info("[mail] HTML邮件发送成功: {} -> {}，主题: {}", to, from, subject);
            return ReturnResult.ok();
        } catch (MessagingException e) {
            log.error("[mail] HTML邮件发送失败: {}", e.getMessage(), e);
            return ReturnResult.error("邮件发送失败: " + e.getMessage());
        }
    }

    /** {@inheritDoc} */
    @Override
    public ReturnResult<Void> sendNoticeMail(String to, String title, String content) {
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
            String from = System.getProperty("spring.mail.from", "no-reply@example.com");
            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(title);
            helper.setText(content, true);
            mailSender.send(mimeMessage);
            log.info("[notice] 站内通知邮件发送成功: {} -> {}，标题: {}", to, from, title);
            return ReturnResult.ok();
        } catch (MessagingException e) {
            log.error("[notice] 站内通知邮件发送失败: {}", e.getMessage(), e);
            return ReturnResult.error("邮件发送失败: " + e.getMessage());
        }
    }
}
