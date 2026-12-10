package com.chua.starter.email.support.mail;

/**
 * 邮件域统一返回信封。
 *
 * <p><b>为什么不用 API 层的 {@code ApiResult}</b>：本模块属于底层能力层，不能依赖 API 层的返回封装（否则构成
 * {@code parent → api} 反向依赖）。前端统一用 {@code unwrapResult} 解 {@code { success, data }} 或
 * {@code { code, data, msg }}，本信封按前者输出，字段语义与 API 层一致，前端无需区分来源。</p>
 *
 * <p>业务失败用 {@link MailboxException} 抛出、由上层异常 advice 翻译；本信封只承载成功结果与可读提示。</p>
 *
 * @param success 是否成功
 * @param data    业务数据
 * @param msg     可读提示（成功时通常为空）
 * @param <T>     业务数据类型
 * @author CH
 * @since 4.0.0.51
 */
public record MailboxResult<T>(boolean success, T data, String msg) {

    /**
     * 成功结果。
     *
     * @param data 业务数据
     * @param <T>  业务数据类型
     * @return 成功信封
     */
    public static <T> MailboxResult<T> ok(T data) {
        return new MailboxResult<>(true, data, null);
    }

    /**
     * 失败结果（仅在需要以 200 表达业务拒绝时使用，常规失败请抛 {@link MailboxException}）。
     *
     * @param msg 可读原因
     * @param <T> 业务数据类型
     * @return 失败信封
     */
    public static <T> MailboxResult<T> fail(String msg) {
        return new MailboxResult<>(false, null, msg);
    }
}
