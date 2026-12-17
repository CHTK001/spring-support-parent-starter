package com.chua.starter.email.support.mail;

import lombok.Data;

import java.io.Serializable;

/**
 * 信箱取信条件。
 *
 * @author CH
 * @since 4.0.0.53
 */
@Data
public class MailboxQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 服务端文件夹名（默认收件箱）
     */
    private String folder = "INBOX";

    /**
     * 本次取多少封（默认 20，实现侧会做上限保护）
     */
    private Integer limit = 20;

    /**
     * 从最新一封往前跳过多少封（分页用）
     */
    private Integer offset = 0;

    /**
     * 只看未读
     */
    private Boolean unreadOnly = Boolean.FALSE;

    /**
     * 只看已读。
     *
     * <p>与 {@link #unreadOnly} 互斥：两者同时为真时以「已读」为准（筛选项是单选，
     * 前端不会同时发，这里只是兜底，避免出现恒空结果）。走过滤后分页，先取标记
     * 再套 offset / limit，不会出现「先取一页再过滤」漏信。</p>
     */
    private Boolean readOnly = Boolean.FALSE;

    /**
     * 只看已标星邮件。
     *
     * <p>IMAP 用服务端 {@code SEARCH FLAGGED}；无标星概念的来源（POP3 / 临时邮箱）
     * 视图 {@code flagged} 恒为空，结果为空而不是回退全量，避免误判「搜到了」。</p>
     */
    private Boolean flaggedOnly = Boolean.FALSE;

    /**
     * 只看带附件的邮件。
     *
     * <p>按转换后的视图 {@code hasAttachment} 过滤：列表视图构建时已解析附件计数，
     * 因此分页必须在过滤后执行，否则会出现「先取一页再过滤」的漏信问题。</p>
     */
    private Boolean attachmentOnly = Boolean.FALSE;

    /**
     * 排序方向：{@code false} 最新在前（默认），{@code true} 最旧在前。
     *
     * <p>offset 是所选方向上的全局位移：{@code oldestFirst=true} 时从最旧一封起数，
     * 因此「加载更多」逐页向后推进，而不是把最新一页倒过来冒充最旧页。</p>
     */
    private Boolean oldestFirst = Boolean.FALSE;

    /**
     * 未读优先：先把未读邮件按时间倒序排在前面，不足一页再用最新的已读邮件补足。
     *
     * <p>只在首屏（{@code offset == 0}）生效：翻页时顺序必须稳定，否则
     * 「加载更多」会因为前面插入未读而重复或漏信。</p>
     */
    private Boolean preferUnread = Boolean.FALSE;

    /**
     * 主题 / 发件人模糊词
     */
    private String keyword;

    /**
     * 只取该时间（毫秒）之后的新邮件，用于「收取范围」过滤。
     *
     * <p>IMAP 可在服务端按内部日期过滤；POP3 无服务端日期搜索，由实现侧在
     * 取回后按 {@link Message#getSentDate()} 在内存过滤。不填表示不限时间。</p>
     */
    private Long since;
}
