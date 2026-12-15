package com.chua.starter.email.support.mail;

import lombok.Data;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 信箱消息视图（收信 / 发信统一结构）。
 *
 * <p>{@code id} 由收信实现决定（IMAP 用 UID，POP3 用序号），只在同一
 * {@code folder} 内唯一，因此取详情时 {@code folder} 必须一起带上。</p>
 *
 * <p>{@code content} 只在取详情时返回；列表接口把它置空，只给 {@code preview}，
 * 避免一屏 20 封 HTML 邮件把响应体撑大。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Data
public class MailboxMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 消息标识（同一文件夹内唯一）
     */
    private String id;

    /**
     * 所属账号标识（统一收件箱聚合时由编排层回填；单账号列表为空，前端用当前账号）
     */
    private String accountId;

    /**
     * 所属账号展示名（邮箱地址优先；单账号列表为空）
     */
    private String accountLabel;

    /**
     * 所在文件夹（服务端名）
     */
    private String folder;

    /**
     * 主题
     */
    private String subject;

    /**
     * 发件人
     */
    private String from;

    /**
     * 收件人
     */
    private String to;

    /**
     * 抄送
     */
    private String cc;

    /**
     * 回复地址（{@code Reply-To}，为空时回复发件人）
     */
    private String replyTo;

    /**
     * 邮件字节数（服务端未提供时为 {@code -1}）
     */
    private long messageSize = -1L;

    /**
     * 发送时间（毫秒）
     */
    private Long sentAt;

    /**
     * 纯文本摘要（列表用）
     */
    private String preview;

    /**
     * 正文（详情用；列表为空）
     */
    private String content;

    /**
     * 正文类型（{@code text} / {@code html}）
     */
    private String contentType;

    /**
     * 是否未读
     */
    private Boolean unread;

    /**
     * 是否已标星（{@code \Flagged}）
     */
    private Boolean flagged;

    /**
     * 邮件自身的 {@code Message-ID}（用于会话归并）
     */
    private String messageId;

    /**
     * 会话归并键：{@code In-Reply-To}，没有时回落到自身的 {@code Message-ID}。
     *
     * <p>前端按「messageId → threadKey」做一次链路归并即可把「回复的回复」
     * 收进同一会话；这里只给直接父级，不做全链路解析（那需要 References）。</p>
     */
    private String threadKey;

    /**
     * 是否带附件
     */
    private Boolean hasAttachment;

    /**
     * 附件元数据（按 MIME 遍历顺序，下载时用其 {@code index}）
     */
    private List<MailboxAttachment> attachments;

    /**
     * 正文内嵌图：{@code Content-ID} → {@code data:} URI。
     *
     * <p>正文里的 {@code <img src="cid:xxx">} 在脱离邮件的环境里无法解析，
     * 收信实现把内嵌图转成 data URI 直接带给前端，由前端替换后再塞进沙箱 iframe。
     * 超过体积上限的图不入表，正文里保留原样（前端显示为裂图，但不影响阅读）。</p>
     */
    private Map<String, String> inlineImages;
}
