package com.chua.starter.ai.capability.error;

import java.util.Map;

/**
 * 能力侧校验失败异常（不依赖业务模块的异常体系）。
 *
 * <p>能力模块（输入校验、模型解析等）不能依赖业务侧的 {@code ApiException} / 视图信封，
 * 否则 parent → api 反向依赖。本异常只携带「业务码 + 人类可读信息 + 结构化明细」，
 * 由宿主/业务侧的异常处理器翻译成各自信封与 HTTP 状态（AI 控制台见
 * {@code AiApiExceptionAdvice}）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class AiCapabilityException extends RuntimeException {

    /**
     * 参数非法（业务侧映射为 HTTP 400）。
     */
    public static final String INVALID_PARAM = "INVALID_PARAM";

    /**
     * 能力未实现/未接通（业务侧映射为 HTTP 501）。
     */
    public static final String NOT_IMPLEMENTED = "NOT_IMPLEMENTED";

    /**
     * 无权限（业务侧映射为 HTTP 403）。
     */
    public static final String FORBIDDEN = "FORBIDDEN";

    private static final long serialVersionUID = 1L;

    private final String code;

    private final transient Map<String, Object> detail;

    /**
     * 构造异常。
     *
     * @param code    机器可读业务码
     * @param message 人类可读信息
     */
    public AiCapabilityException(String code, String message) {
        this(code, message, null);
    }

    /**
     * 构造异常（带结构化明细）。
     *
     * @param code    机器可读业务码
     * @param message 人类可读信息
     * @param detail  明细，可为空
     */
    public AiCapabilityException(String code, String message, Map<String, Object> detail) {
        super(message);
        this.code = code;
        this.detail = detail;
    }

    /**
     * 业务码。
     *
     * @return 机器可读业务码
     */
    public String getCode() {
        return code;
    }

    /**
     * 结构化明细。
     *
     * @return 明细，可能为空
     */
    public Map<String, Object> getDetail() {
        return detail;
    }
}
