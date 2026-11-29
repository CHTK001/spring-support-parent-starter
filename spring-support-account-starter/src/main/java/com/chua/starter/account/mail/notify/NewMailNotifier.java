package com.chua.starter.account.mail.notify;

import com.chua.starter.account.mail.MailboxMessage;

/**
 * 新邮件通知契约。
 *
 * <p>账号模块只负责「发现新邮件」，怎么通知由实现方决定：</p>
 * <ul>
 *   <li>统一 SSE 通道由账号模块自带的 {@code AccountEventSseService} 承担，无需额外依赖；</li>
 *   <li>Socket 推送是可选扩展，实现放在独立的
 *       {@code spring-support-account-socket-starter}，按需引入或经 OSGi 后装。</li>
 * </ul>
 *
 * <p>本接口刻意留在账号模块（业务归属方），实现方反向依赖账号模块，
 * 账号模块不感知任何具体传输协议——删除实现 starter 后账号模块仍可编译、
 * 轮询与 SSE 通知照常工作，不产生「缺类启动失败」。</p>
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
