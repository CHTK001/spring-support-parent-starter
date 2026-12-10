package com.chua.starter.email.support.mail;

/**
 * 业务配置选定的发信账号（可选能力）。
 *
 * <p>配置管理为邮件 / 短信指定了具体账号（如 {@code smtp.accountId} / {@code sms.accountId}）
 * 时优先用它。没有实现或实现返回空时，回落 {@link MailboxCredentialResolver#resolveDefault(String)}
 * 的默认解析，不影响任何部署的行为。</p>
 *
 * <p>由上层（account）实现：账号选择存什么、存哪里属上层业务，本模块只消费一个标识。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface MailboxAccountSelection {

    /**
     * 取业务配置为指定种类选定的账号。
     *
     * @param kind 账号种类（EMAIL / SMS）
     * @return 账号标识；未配置或已失效返回 {@code null}
     */
    String selectAccountId(String kind);
}
