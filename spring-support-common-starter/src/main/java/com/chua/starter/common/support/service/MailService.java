package com.chua.starter.common.support.service;

import com.chua.common.support.lang.code.ReturnResult;

import java.util.List;

/**
 * 邮件发送契约；SMTP 实现由独立的 spring-support-mail-starter 提供。
 *
 * <p>消费方按需查询本契约 Bean，未安装实现时按功能不可用处理。</p>
 *
 * @author CH
 * @since 2026/8/4
 */
public interface MailService {

    /**
     * 发送简单文本邮件。
     * @param to 收件人
     * @param subject 邮件主题
     * @param content 邮件正文
     * @return 真实发送结果
     */
    ReturnResult<Void> sendSimpleMail(String to, String subject, String content);

    /**
     * 发送带附件的 HTML 邮件。
     * @param to 收件人
     * @param subject 邮件主题
     * @param content HTML 正文
     * @param files 附件路径
     * @return 真实发送结果
     */
    ReturnResult<Void> sendHtmlMail(String to, String subject, String content, List<String> files);

    /**
     * 发送 HTML 通知邮件。
     * @param to 收件人
     * @param title 邮件标题
     * @param content HTML 正文
     * @return 真实发送结果
     */
    ReturnResult<Void> sendNoticeMail(String to, String title, String content);
}
