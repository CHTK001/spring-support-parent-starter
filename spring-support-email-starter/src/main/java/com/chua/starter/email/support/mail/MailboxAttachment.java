package com.chua.starter.email.support.mail;

import lombok.Data;

import java.io.Serializable;

/**
 * 邮件附件元数据（不含内容）。
 *
 * <p>附件内容按需下载，列表与详情只回元数据，避免一封带 20MB 附件的邮件
 * 把详情响应体撑爆。{@code index} 是下载用的序号，由收信实现按 MIME 遍历顺序
 * 生成，同一封邮件内稳定；不支持下载的来源（POP3 / 临时邮箱）固定为
 * {@code -1}，界面据此禁用下载入口而不是等点了才报错。</p>
 *
 * @author CH
 * @since 4.0.0.53
 */
@Data
public class MailboxAttachment implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 下载序号（0 起；{@code -1} 表示该来源不支持下载）
     */
    private int index = -1;

    /**
     * 文件名（已解码 RFC 2047 编码）
     */
    private String name;

    /**
     * MIME 类型
     */
    private String contentType;

    /**
     * 字节数（服务端未提供时为 {@code -1}）
     */
    private long size = -1L;
}
