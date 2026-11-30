package com.chua.starter.common.support.http.soap;

/**
 * SOAP 协议版本，集中 SOAP 1.1 与 1.2 的报文差异。
 *
 * <p>两者的差别只有三处，全部收敛在本枚举里，调用方不必在各处判断版本：</p>
 * <ul>
 *   <li><b>信封命名空间</b>：1.1 是 {@code http://schemas.xmlsoap.org/soap/envelope/}，
 *   1.2 是 {@code http://www.w3.org/2003/05/soap-envelope}；</li>
 *   <li><b>动作传递</b>：1.1 走独立的 {@code SOAPAction} 请求头（值必须带引号），
 *   1.2 把动作放进 {@code Content-Type} 的 {@code action} 参数；</li>
 *   <li><b>Content-Type</b>：1.1 是 {@code text/xml}，1.2 是 {@code application/soap+xml}。</li>
 * </ul>
 *
 * <p>默认取 {@link #SOAP_11}：现网多数企业服务（以及 .NET / Axis 老服务）仍是 1.1。</p>
 *
 * @author CH
 * @since 4.0.0.56
 */
public enum SoapVersion {

    /**
     * SOAP 1.1：{@code text/xml} + {@code SOAPAction} 头。
     */
    SOAP_11("1.1", "http://schemas.xmlsoap.org/soap/envelope/", "text/xml; charset=UTF-8", true),

    /**
     * SOAP 1.2：{@code application/soap+xml} + {@code Content-Type} 的 {@code action} 参数。
     */
    SOAP_12("1.2", "http://www.w3.org/2003/05/soap-envelope", "application/soap+xml; charset=UTF-8", false);

    /** 版本号字面量，用于日志与异常信息。 */
    private final String label;

    /** 信封（{@code soap:Envelope}）命名空间。 */
    private final String envelopeNamespace;

    /** 基础 {@code Content-Type}（已含 UTF-8 字符集）。 */
    private final String baseContentType;

    /** 动作是否走独立的 {@code SOAPAction} 请求头。 */
    private final boolean soapActionHeader;

    SoapVersion(String label, String envelopeNamespace, String baseContentType, boolean soapActionHeader) {
        this.label = label;
        this.envelopeNamespace = envelopeNamespace;
        this.baseContentType = baseContentType;
        this.soapActionHeader = soapActionHeader;
    }

    /**
     * 版本号字面量（如 {@code 1.1}）。
     *
     * @return 版本号
     */
    public String label() {
        return label;
    }

    /**
     * 信封命名空间。
     *
     * @return 命名空间 URI
     */
    public String envelopeNamespace() {
        return envelopeNamespace;
    }

    /**
     * 计算本次请求的 {@code Content-Type}。
     *
     * <p>1.2 会把动作拼成 {@code action="..."} 参数；1.1 的动作用 {@code SOAPAction} 头传，
     * 这里只返回基础类型。</p>
     *
     * @param soapAction 动作 URI，可为 null
     * @return 完整的 {@code Content-Type} 值
     */
    public String contentType(String soapAction) {
        if (soapActionHeader || soapAction == null || soapAction.isBlank()) {
            return baseContentType;
        }
        return baseContentType + "; action=\"" + soapAction + "\"";
    }

    /**
     * 是否使用独立的 {@code SOAPAction} 请求头（仅 1.1）。
     *
     * @return true 表示动作放在 {@code SOAPAction} 头
     */
    public boolean usesSoapActionHeader() {
        return soapActionHeader;
    }
}
