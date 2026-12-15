package com.chua.starter.email.support.mail;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 统一收件箱里单个账号取信失败的原因。
 *
 * @author CH
 * @since 4.0.0.53
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MailboxUnifiedFailure implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 账号标识（内部路由用，界面只显示 {@code accountLabel}）
     */
    private String accountId;

    /**
     * 账号展示名（邮箱地址优先）
     */
    private String accountLabel;

    /**
     * 失败原因（可读）
     */
    private String reason;
}
