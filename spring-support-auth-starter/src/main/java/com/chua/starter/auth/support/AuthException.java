package com.chua.starter.auth.support;

/**
 * 认证协议异常（带业务码，便于上层转成 401/403 或可读文案）。
 *
 * @author CH
 * @since 4.0.0.61
 */
public class AuthException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * 失败码，如 {@code TOKEN_INVALID} / {@code TICKET_INVALID}。
     */
    private final String code;

    /**
     * 构造。
     *
     * @param code    失败码
     * @param message 说明
     */
    public AuthException(String code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 构造（含原因）。
     *
     * @param code    失败码
     * @param message 说明
     * @param cause   原因
     */
    public AuthException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    /**
     * 失败码。
     *
     * @return 失败码
     */
    public String getCode() {
        return code;
    }
}
