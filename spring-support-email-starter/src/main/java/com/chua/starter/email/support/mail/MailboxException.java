package com.chua.starter.email.support.mail;

/**
 * 邮件域业务异常。
 *
 * <p>本模块不依赖 API 层的 {@code ApiException}（那是上层统一返回信封的一部分），
 * 只抛本异常并带一个稳定的业务码；由上层 Controller 或异常 advice 翻译成自己的响应体。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class MailboxException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * 业务码（上层自行映射，如 {@code MAILBOX_NOT_FOUND}）
     */
    private final String code;

    /**
     * 构造。
     *
     * @param code    业务码
     * @param message 可读原因（面向用户）
     */
    public MailboxException(String code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 构造（带原因）。
     *
     * @param code    业务码
     * @param message 可读原因
     * @param cause   上游异常
     */
    public MailboxException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    /**
     * 业务码。
     *
     * @return 业务码
     */
    public String getCode() {
        return code;
    }
}
