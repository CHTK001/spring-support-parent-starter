package com.chua.starter.email.support.mail;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 统一收件箱聚合结果。
 *
 * <p>把当前用户可见的全部邮箱账号收件箱汇总成一页：每封信额外带
 * {@code accountId} / {@code accountLabel}，让前端能路由到所属账号的详情与写动作；
 * 单个账号连不上时只记 {@code failures} 的可读原因，不中断其余账号的列表。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Data
public class MailboxUnifiedPage implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 本页邮件（按所选方向排序；每封带 {@code accountId}）
     */
    private List<MailboxMessage> messages;

    /**
     * 是否还有下一页（按全局 offset + 本页条数判断）
     */
    private Boolean hasMore;

    /**
     * 参与聚合的邮箱账号数
     */
    private Integer accountCount;

    /**
     * 取信失败的账号及原因（账号名 + 原因），为空表示全部成功
     */
    private List<MailboxUnifiedFailure> failures;
}
