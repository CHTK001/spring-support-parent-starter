package com.chua.starter.email.support.mail;

/**
 * 通道级发送日志落库契约。
 *
 * <p><b>为什么由上层实现</b>：发送日志表与查询接口属于 message 域（{@code /sendlog} 菜单、
 * {@code SysAccountSendLogMapper}）。邮件域只负责「发出去了、耗时多少、成功与否」，
 * 落库规则（异步写、字段截断、清理策略）归对方。本模块直接写那张表即构成跨域写库（{@code 规则.md} R2）。</p>
 *
 * <p><b>缺失即降级</b>：宿主没装配实现时发送照常完成，只是不落日志，不抛异常。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface MailboxSendLogSink {

    /**
     * 记录一条发送日志（实现方自行决定同步或异步写入）。
     *
     * @param entry 日志内容
     */
    void record(MailboxSendLogEntry entry);

    /**
     * 一条发送日志（纯数据，字段语义与 message 的发送日志表一致）。
     *
     * @param kind        账号种类（EMAIL / SMS）
     * @param accountId   账号标识
     * @param accountName 账号展示名
     * @param provider    通道标识
     * @param target      收件方
     * @param cc          抄送（逗号分隔，可空）
     * @param subject     主题
     * @param content     正文
     * @param templateCode 模板编码
     * @param costMs      耗时毫秒
     * @param source      来源标记
     * @param success     是否成功
     * @param messageId   通道返回的消息标识
     * @param error       失败原因
     */
    record MailboxSendLogEntry(
            String kind,
            String accountId,
            String accountName,
            String provider,
            String target,
            String cc,
            String subject,
            String content,
            String templateCode,
            long costMs,
            String source,
            boolean success,
            String messageId,
            String error) {
    }
}
