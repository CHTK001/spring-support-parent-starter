package com.chua.starter.email.support.mail;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 信箱概览：账号能否收信 / 发信，以及可用的文件夹。
 *
 * <p>界面用它决定右侧按钮是否可点、空态提示什么原因，因此
 * {@code message} 必须写清「为什么不可用」（没有收信实现 / 缺少主机 / 缺少凭据）。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Data
public class MailboxOverview implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 账号标识
     */
    private String accountId;

    /**
     * 账号种类（EMAIL / SMS）
     */
    private String kind;

    /**
     * 账号展示名
     */
    private String accountName;

    /**
     * 账号地址（邮箱地址 / 手机号）
     */
    private String address;

    /**
     * 是否具备收信能力
     */
    private Boolean supported;

    /**
     * 是否具备发信能力
     */
    private Boolean sendable;

    /**
     * 收信实现标识（如 {@code email-imap}）
     */
    private String provider;

    /**
     * 是否支持修改已读标记。
     *
     * <p>只读来源（临时邮箱、接码平台）没有回写能力，界面据此禁用按钮，
     * 而不是等用户点了才报「不支持」。</p>
     */
    private Boolean modifiable;

    /**
     * 是否支持删除邮件
     */
    private Boolean deletable;

    /**
     * 是否支持下载附件
     *
     * <p>POP3 与临时邮箱只解析附件名、取不到字节，界面据此隐藏下载入口，
     * 只在附件行显示「仅可查看文件名」。</p>
     */
    private Boolean attachable;

    /**
     * 是否支持移动邮件（含归档）
     */
    private Boolean movable;

    /**
     * 是否支持标星
     */
    private Boolean flaggable;

    /**
     * 是否支持导出原始邮件（{@code .eml}）
     */
    private Boolean rawable;

    /**
     * 是否支持保存草稿到草稿箱
     */
    private Boolean draftable;

    /**
     * 不可用原因（可用时为空）
     */
    private String message;

    /**
     * 可用文件夹
     */
    private List<MailboxFolder> folders;
}
