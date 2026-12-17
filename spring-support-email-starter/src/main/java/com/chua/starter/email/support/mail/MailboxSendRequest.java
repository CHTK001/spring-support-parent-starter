package com.chua.starter.email.support.mail;

import lombok.Data;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 发信箱提交体。
 *
 * <p>发送统一走 utils 的 {@code MessagePush} SPI：邮件用 {@code email}，
 * 短信统一用 {@code sms}（sms4j），厂商按账号 {@code vendor} 选择（{@code sms.supplier}）。
 * 模板发送用 {@code templateCode} + {@code templateParams}，由实现侧替换占位符。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Data
public class MailboxSendRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 收件人（邮件地址 / 手机号）
     */
    private String to;

    /**
     * 抄送（仅邮件）
     */
    private List<String> cc;

    /**
     * 主题（仅邮件）
     */
    private String subject;

    /**
     * 正文
     */
    private String content;

    /**
     * 正文类型（{@code text} / {@code html}）
     */
    private String contentType;

    /**
     * 发送方式（仅短信）：{@code template} = 模板 ID 发送，{@code content} = 自有内容发送；
     * 留空按「有模板用模板、否则用内容」自动判断。
     */
    private String mode;

    /**
     * 决策模板编码（短信 / 邮件模板）
     */
    private String templateCode;

    /**
     * 模板参数
     */
    private Map<String, String> templateParams;

    /**
     * 调用来源标识（如 {@code system:sms-code} / {@code system:message-push}），
     * 仅用于发送日志归因，不参与发送本身。
     */
    private String source;

    /**
     * 是否请求阅读回执（仅 HTML 邮件生效）。
     *
     * <p>后端开关 {@code plugin.email.tracking.enabled} 关闭、正文不是 HTML、
     * 或推不出收件人可达的外部地址时，本字段不产生任何效果，正文原样发出。</p>
     */
    private boolean tracking;
}
