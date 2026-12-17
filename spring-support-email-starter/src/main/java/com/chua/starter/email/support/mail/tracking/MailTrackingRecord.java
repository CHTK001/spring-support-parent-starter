package com.chua.starter.email.support.mail.tracking;

/**
 * 一条发信追踪记录（阅读回执）。
 *
 * <p>只记录「这封信被打开了多少次、最近一次是什么时候」，不记录正文与附件，
 * 也不回写邮件服务器。{@code to} / {@code subject} 用于界面对账，
 * {@code ip} / {@code userAgent} 只保留最近一次（客户端会代理图片，IP 不一定代表收件人）。</p>
 *
 * @param id          追踪标识（URL 里的随机串，不可枚举）
 * @param accountId   发信账号标识
 * @param accountName 发信账号展示名
 * @param to          收件人（原样保存提交值）
 * @param subject     主题
 * @param sentAt      发送时间（毫秒）
 * @param openCount   打开次数（像素被请求的次数）
 * @param firstOpenAt 首次打开时间（毫秒，未打开为 {@code null}）
 * @param lastOpenAt  最近一次打开时间（毫秒，未打开为 {@code null}）
 * @param lastIp      最近一次请求来源 IP
 * @param lastUserAgent 最近一次请求的 UA
 */
public record MailTrackingRecord(String id, String accountId, String accountName, String to, String subject,
                                 long sentAt, int openCount, Long firstOpenAt, Long lastOpenAt,
                                 String lastIp, String lastUserAgent) {

    /**
     * 记录一次打开。
     *
     * @param at 打开时间（毫秒）
     * @param ip 来源 IP（可空）
     * @param ua 来源 UA（可空）
     * @return 更新后的记录副本
     */
    public MailTrackingRecord opened(long at, String ip, String userAgent) {
        return new MailTrackingRecord(id, accountId, accountName, to, subject, sentAt,
                openCount + 1,
                firstOpenAt == null ? at : firstOpenAt,
                at,
                ip,
                userAgent);
    }
}
