package com.chua.starter.common.support.http.soap;

import com.chua.common.support.network.invoker.InvocationRequest;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次 SOAP 调用的报文内容：动作、SOAP Header 块、Body 内容。
 *
 * <p>本类只描述「要发什么」，不含地址、超时与协议版本——那三项属于端点，
 * 由 {@link SoapClient} 持有。同一个请求可以换客户端重发（例如灰度切换地址），
 * 反之一个客户端也可以连发多个请求。</p>
 *
 * <p>Body 有两种给法，二选一：</p>
 * <ul>
 *   <li><b>整段原始 XML</b>：{@code body("<ns:Add xmlns:ns=\"urn:x\"><a>1</a></ns:Add>")}，
 *   适合报文结构复杂、或直接由模板生成的场景；</li>
 *   <li><b>按元素拼</b>：{@code operation("urn:x", "Add").parameter("a", 1)}，
 *   文本值自动做 XML 转义，适合参数简单的场景。</li>
 * </ul>
 *
 * <p><b>为什么 Header 只收原始 XML</b>：SOAP Header 块是任意命名空间的任意结构
 * （{@code wsse:Security}、{@code wsa:To} 等），用少量参数拼不出来，强行封装只会
 * 让调用方绕开它。原始 XML 由调用方给出，本类原样嵌进信封。</p>
 *
 * <p>本类不可变；{@link #headers()} 返回只读列表。</p>
 *
 * <p>本类同时是 {@link InvocationRequest}：可直接交给 {@link SoapInvoker#invoke} 执行，
 * 不需要先声明接口。</p>
 *
 * @param soapAction SOAP 动作 URI，可为 null（此时用 {@link SoapClient} 上的默认动作）
 * @param headers    SOAP Header 块列表（每项是一段完整 XML），非 null
 * @param body       信封 {@code Body} 的内容 XML，非空
 * @author CH
 * @since 4.0.0.56
 */
public record SoapRequest(String soapAction, List<String> headers, String body) implements InvocationRequest {

    /** XML 声明；统一 UTF-8，与 {@link SoapVersion} 里的字符集保持一致。 */
    private static final String XML_DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>";

    /** 信封元素名（带 {@code soap} 前缀）。 */
    private static final String ENVELOPE = "soap:Envelope";

    /** 信封头元素名（带 {@code soap} 前缀）。 */
    private static final String HEADER = "soap:Header";

    /** 信封体元素名（带 {@code soap} 前缀）。 */
    private static final String BODY = "soap:Body";

    /** 信封命名空间前缀。 */
    private static final String PREFIX = "soap";

    /**
     * 规整入参：Header 做防御性拷贝，Body 必须非空。
     *
     * <p>Body 为空时立刻抛错而不是等到发请求：空 Body 的信封必然被上游拒绝，
     * 早失败能直接指出是调用方漏了 {@code body(...)} / {@code operation(...)}。</p>
     *
     * @param soapAction SOAP 动作 URI
     * @param headers    SOAP Header 块列表
     * @param body       信封 Body 内容
     */
    public SoapRequest {
        headers = headers == null ? List.of() : List.copyOf(headers);
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("SOAP 请求体不能为空：请用 body(...) 或 operation(...) 设置");
        }
    }

    /**
     * 创建构建器。
     *
     * @return 构建器
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * 用一段原始 Body XML 创建请求（不带动作与 Header）。
     *
     * @param body 信封 Body 的内容 XML
     * @return 请求
     */
    public static SoapRequest of(String body) {
        return builder().body(body).build();
    }

    /**
     * 拼装完整信封。
     *
     * <p>返回的字符串用于发送，也用于排查——上游报「报文格式不对」时，
     * 把它打出来比猜更省事。</p>
     *
     * @param version SOAP 版本，null 时按 {@link SoapVersion#SOAP_11}
     * @return 完整信封 XML
     */
    public String envelope(SoapVersion version) {
        SoapVersion resolved = version == null ? SoapVersion.SOAP_11 : version;
        StringBuilder sb = new StringBuilder(body.length() + 256);
        sb.append(XML_DECLARATION)
                .append('<').append(ENVELOPE)
                .append(" xmlns:").append(PREFIX)
                .append("=\"").append(resolved.envelopeNamespace()).append("\">");
        if (!headers.isEmpty()) {
            sb.append('<').append(HEADER).append('>');
            for (String block : headers) {
                sb.append(block);
            }
            sb.append("</").append(HEADER).append('>');
        }
        sb.append('<').append(BODY).append('>')
                .append(body)
                .append("</").append(BODY).append('>')
                .append("</").append(ENVELOPE).append('>');
        return sb.toString();
    }

    /**
     * SOAP 请求构建器。
     *
     * <p>{@link #body(String)} 与 {@link #operation(String, String)} 互斥：
     * 同时设置时以最后调用的那个为准（后者会把前者覆盖），避免拼出两个 Body 根元素。</p>
     *
     * @author CH
     * @since 4.0.0.56
     */
    public static final class Builder {

        /** SOAP 动作 URI。 */
        private String soapAction;

        /** Header 块列表。 */
        private final List<String> headers = new ArrayList<>();

        /** 整段原始 Body；非 null 表示走原始模式。 */
        private String rawBody;

        /** 业务根元素的命名空间。 */
        private String operationNamespace;

        /** 业务根元素的本地名。 */
        private String operationName;

        /** 业务根元素下的子元素 XML。 */
        private final List<String> operationParts = new ArrayList<>();

        private Builder() {
        }

        /**
         * 设置 SOAP 动作 URI。
         *
         * <p>SOAP 1.1 会写进 {@code SOAPAction} 请求头，1.2 会写进 {@code Content-Type}
         * 的 {@code action} 参数，差异由 {@link SoapVersion} 处理。</p>
         *
         * @param soapAction 动作 URI
         * @return 当前构建器
         */
        public Builder soapAction(String soapAction) {
            this.soapAction = soapAction;
            return this;
        }

        /**
         * 追加一个 SOAP Header 块。
         *
         * @param xml 完整的一段 XML（可含多个元素），空白时忽略
         * @return 当前构建器
         */
        public Builder header(String xml) {
            if (xml != null && !xml.isBlank()) {
                headers.add(xml);
            }
            return this;
        }

        /**
         * 直接给出整段 Body XML。
         *
         * @param xml 信封 Body 的内容 XML
         * @return 当前构建器
         */
        public Builder body(String xml) {
            this.rawBody = xml;
            return this;
        }

        /**
         * 声明业务根元素，后续 {@link #parameter(String, Object)} / {@link #element(String)}
         * 都挂在它下面。
         *
         * <p>根元素用默认命名空间形式（{@code <Add xmlns="urn:x">}），子元素自动继承，
         * 调用方不必为每个参数写前缀。</p>
         *
         * @param namespaceUri 命名空间 URI，可为 null（表示不带命名空间）
         * @param localName    元素本地名
         * @return 当前构建器
         */
        public Builder operation(String namespaceUri, String localName) {
            this.operationNamespace = namespaceUri;
            this.operationName = localName;
            return this;
        }

        /**
         * 在业务根元素下追加一个文本参数。
         *
         * <p>值统一走 {@link String#valueOf(Object)} 再转义，{@code & < > " '} 不会破坏报文。
         * 值为 null 时输出自闭合元素（{@code <name/>}），多数 SOAP 栈按空值处理。</p>
         *
         * @param name  参数名（元素本地名）
         * @param value 参数值，可为 null
         * @return 当前构建器
         */
        public Builder parameter(String name, Object value) {
            if (name == null || name.isBlank()) {
                return this;
            }
            operationParts.add(value == null
                    ? "<" + name + "/>"
                    : "<" + name + ">" + SoapXml.escape(String.valueOf(value)) + "</" + name + ">");
            return this;
        }

        /**
         * 在业务根元素下追加一段原始 XML（用于嵌套结构）。
         *
         * @param xml 子元素 XML，空白时忽略
         * @return 当前构建器
         */
        public Builder element(String xml) {
            if (xml != null && !xml.isBlank()) {
                operationParts.add(xml);
            }
            return this;
        }

        /**
         * 构建请求。
         *
         * @return 请求
         * @throws IllegalArgumentException Body 为空（既没给 {@code body} 也没给 {@code operation}）
         */
        public SoapRequest build() {
            return new SoapRequest(soapAction, headers, resolveBody());
        }

        /**
         * 计算 Body：原始模式优先，其次按业务根元素拼装。
         *
         * @return Body 内容 XML；都没有时返回 null，交由 {@link SoapRequest} 的构造器拒绝
         */
        private String resolveBody() {
            if (rawBody != null && !rawBody.isBlank()) {
                return rawBody;
            }
            if (operationName == null || operationName.isBlank()) {
                return null;
            }
            StringBuilder sb = new StringBuilder(operationName.length() * 2 + 64);
            sb.append('<').append(operationName);
            if (operationNamespace != null && !operationNamespace.isBlank()) {
                sb.append(" xmlns=\"").append(SoapXml.escape(operationNamespace)).append('"');
            }
            if (operationParts.isEmpty()) {
                return sb.append("/>").toString();
            }
            sb.append('>');
            for (String part : operationParts) {
                sb.append(part);
            }
            return sb.append("</").append(operationName).append('>').toString();
        }
    }
}
