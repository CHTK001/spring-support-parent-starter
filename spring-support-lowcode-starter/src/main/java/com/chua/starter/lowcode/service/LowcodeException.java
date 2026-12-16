package com.chua.starter.lowcode.service;

/**
 * 低代码业务校验异常。
 *
 * <p>只表达「用户输入不合法」这类可读错误，由控制器转成业务错误码，
 * 不携带堆栈细节给前端。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class LowcodeException extends RuntimeException {

    /**
     * 构造业务异常。
     *
     * @param message 可读原因
     */
    public LowcodeException(String message) {
        super(message);
    }
}
