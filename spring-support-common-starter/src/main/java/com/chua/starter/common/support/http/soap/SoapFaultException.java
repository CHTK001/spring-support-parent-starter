package com.chua.starter.common.support.http.soap;

import com.chua.starter.common.support.http.ChannelHttp;
import com.chua.starter.common.support.http.ChannelHttpException;
import lombok.Getter;

/**
 * 上游返回了 SOAP {@code Fault}（业务失败），而不是预期的响应体。
 *
 * <p><b>为什么单独一个类型</b>：SOAP 把「业务失败」也放在 HTTP 响应体里，常见形态是
 * <b>HTTP 500 + {@code soap:Fault}</b>。如果只按 HTTP 状态码判断，调用方拿到的是一句
 * 「上游 500」，真正的 {@code faultstring}（例如「余额不足」「订单号不存在」）就丢了。
 * 本类把 Fault 的三个要素（{@code faultcode} / {@code faultstring} / {@code detail}）
 * 原样带出来，调用方可以据此给出可操作的提示。</p>
 *
 * <p>继承 {@link ChannelHttpException}：SOAP Fault 天然是一次失败的渠道调用，
 * 消费方按 {@code ChannelException} 捕获即可，不必为 SOAP 单独建一套异常分支。
 * 错误码固定为 {@link ChannelHttp#CODE_UPSTREAM_ERROR}——对上层而言这就是上游错误；
 * 具体语义看 {@link #getFaultCode()}。</p>
 *
 * <p>{@link #getMessage()} 已把 {@code faultcode} 与 {@code faultstring} 拼好，
 * 直接记日志或回显即可；{@link #getDetailXml()} 与 {@link #getRawBody()} 用于排查。</p>
 *
 * @author CH
 * @since 4.0.0.56
 */
@Getter
public class SoapFaultException extends ChannelHttpException {

    /**
     * SOAP 1.1 的 {@code faultcode} 或 1.2 的 {@code Code/Value}；报文未给出时为 null。
     */
    private final String faultCode;

    /**
     * SOAP 1.1 的 {@code faultstring} 或 1.2 的 {@code Reason/Text}；报文未给出时为 null。
     */
    private final String faultString;

    /**
     * {@code detail} 元素的内部 XML（已序列化）；无 detail 时为 null。
     */
    private final String detailXml;

    /**
     * 原始响应体，便于排查上游到底返回了什么。
     */
    private final String rawBody;

    /**
     * 构造 SOAP Fault 异常。
     *
     * @param faultCode   Fault 错误码，可为 null
     * @param faultString Fault 描述，可为 null
     * @param detailXml   detail 内部 XML，可为 null
     * @param httpStatus  上游 HTTP 状态码（Fault 常见于 500）
     * @param rawBody     原始响应体，可为 null
     */
    public SoapFaultException(String faultCode, String faultString, String detailXml, int httpStatus, String rawBody) {
        super(ChannelHttp.CODE_UPSTREAM_ERROR, httpStatus, describe(faultCode, faultString, detailXml), null);
        this.faultCode = faultCode;
        this.faultString = faultString;
        this.detailXml = detailXml;
        this.rawBody = rawBody;
    }

    /**
     * 拼装人类可读信息：优先 {@code faultstring}，缺省时退回 {@code faultcode}，
     * 两者都没有才用通用文案。
     *
     * @param faultCode   Fault 错误码
     * @param faultString Fault 描述
     * @param detailXml   detail 内部 XML
     * @return 异常信息
     */
    private static String describe(String faultCode, String faultString, String detailXml) {
        StringBuilder sb = new StringBuilder("SOAP Fault");
        if (faultCode != null && !faultCode.isBlank()) {
            sb.append('[').append(faultCode).append(']');
        }
        sb.append(": ");
        if (faultString != null && !faultString.isBlank()) {
            sb.append(faultString);
        } else {
            sb.append("上游未给出 faultstring");
        }
        if (detailXml != null && !detailXml.isBlank()) {
            sb.append("；detail=").append(ChannelHttp.truncate(detailXml));
        }
        return sb.toString();
    }
}
