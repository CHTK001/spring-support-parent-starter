package com.chua.starter.email.support.mail.notify;

import com.chua.starter.email.support.mail.MailboxMessage;

/**
 * 新邮件通知契约。
 *
 * <p>新邮件通知由实现方决定，轮询器只负责「发现新邮件」：</p>
 * <ul>
 *   <li>统一 SSE 通道由消息模块发布 {@code AccountRealtimeEvent} 公共事件，
 *       账号模块消费后经自带的 {@code AccountEventSseService} 广播，无需本模块依赖账号内部实现；</li>
 *   <li>Socket 推送由本模块内置实现，按宿主的 Socket 启用状态与会话模板装配。</li>
 * </ul>
 *
 * <p>本接口留在消息模块（新邮件发现的归属方），实现方按契约实现即可；
 * 删除实现 starter 后轮询与 SSE 通知照常工作，不产生「缺类启动失败」。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
public interface NewMailNotifier {

    /**
     * 通知一批新邮件。
     *
     * <p>实现方不得抛出异常：通知失败属于旁路故障，不能影响轮询主流程。</p>
     *
     * @param accountId   产生新邮件的账号标识
     * @param accountName 账号名称（展示用）
     * @param count       新邮件条数
     * @param latest      最新一封（含主题、发件人、发送时间）
     */
    void publish(String accountId, String accountName, int count, MailboxMessage latest);
}
