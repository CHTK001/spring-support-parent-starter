package com.chua.starter.common.support.http.soap;

import com.chua.starter.common.support.http.ChannelHttp;
import com.chua.starter.common.support.http.ChannelHttpException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * SOAP 客户端：一个端点 + 默认协议配置，{@link #send(SoapRequest)} 发出一次调用。
 *
 * <p><b>链式用法</b>（最常见，一次写完）：</p>
 * <pre>
 * SoapResponse response = SoapClient.create("http://host/ws/Weather")
 *         .soapAction("urn:Weather#Query")
 *         .send(b -&gt; b.operation("urn:Weather", "Query").parameter("city", "杭州"));
 * String temperature = response.text("Temperature");
 * </pre>
 *
 * <p><b>复用同一个端点连发多个请求</b>：配置一次，反复 {@code send} 不同的
 * {@link SoapRequest}；动作也可以按请求覆盖（{@link SoapRequest#soapAction()} 优先）。</p>
 *
 * <p><b>传输层</b>：报文经 {@link ChannelHttp#postRaw} 发出，与渠道类客户端共用同一套
 * {@code java.net.http.HttpClient}、超时与异常口径，不引入额外的 SOAP 栈或第三方依赖。
 * 之所以用「原样返回」的 {@code postRaw} 而不是 {@link ChannelHttp#postJson}：SOAP 的
 * 业务失败是 <b>HTTP 500 + {@code soap:Fault}</b>，按普通 REST 语义直接抛错的话，
 * 上游给出的 {@code faultstring} 就丢了。</p>
 *
 * <p><b>线程安全</b>：配置方法（{@code soapVersion} / {@code soapAction} / {@code header} /
 * {@code timeout}）不是线程安全的，应在单线程里配置完；配置完成后 {@link #send(SoapRequest)}
 * 只读不改，可以被多个线程并发调用。</p>
 *
 * @author CH
 * @since 4.0.0.56
 */
public final class SoapClient {

    /** 请求头名：报文类型（SOAP 1.1 与 1.2 取值不同，见 {@link SoapVersion}）。 */
    private static final String HEADER_CONTENT_TYPE = "Content-Type";

    /** 请求头名：SOAP 1.1 专用的动作头。 */
    private static final String HEADER_SOAP_ACTION = "SOAPAction";

    /** 目标端点地址。 */
    private final String url;

    /** 附加请求头（除协议头之外调用方自己加的头）。 */
    private final Map<String, String> headers = new LinkedHashMap<>();

    /** SOAP 版本，默认 {@link SoapVersion#SOAP_11}。 */
    private SoapVersion soapVersion = SoapVersion.SOAP_11;

    /** 默认 SOAP 动作；请求自带的动作优先。 */
    private String soapAction;

    /** 单次请求超时。 */
    private Duration timeout = ChannelHttp.DEFAULT_TIMEOUT;

    private SoapClient(String url) {
        this.url = url;
    }

    /**
     * 创建客户端。
     *
     * @param url 目标端点地址（通常是 WSDL 里 {@code soap:address} 的 {@code location}）
     * @return 客户端
     * @throws IllegalArgumentException 地址为空
     */
    public static SoapClient create(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("SOAP 端点地址不能为空");
        }
        return new SoapClient(url.trim());
    }

    /**
     * 设置 SOAP 版本。
     *
     * @param version 版本，null 时保持当前值
     * @return 当前客户端
     */
    public SoapClient soapVersion(SoapVersion version) {
        if (version != null) {
            this.soapVersion = version;
        }
        return this;
    }

    /**
     * 设置默认 SOAP 动作。
     *
     * <p>多数服务端会校验动作（1.1 比对 {@code SOAPAction} 头，1.2 比对 {@code Content-Type}
     * 的 {@code action} 参数），值与 WSDL 的 {@code soapAction} 一致；少数服务端不校验，
     * 此时可以不给。</p>
     *
     * @param soapAction 动作 URI，可为 null 表示不带动作
     * @return 当前客户端
     */
    public SoapClient soapAction(String soapAction) {
        this.soapAction = soapAction;
        return this;
    }

    /**
     * 追加一个自定义请求头（HTTP 层，不是 SOAP Header 块）。
     *
     * <p>SOAP Header 块属于报文内容，用 {@link SoapRequest.Builder#header(String)}；
     * 本方法加的是 HTTP 头，例如网关的 {@code Authorization} 或 {@code Host}。</p>
     *
     * @param name  头名，空白时忽略
     * @param value 头值，空白时忽略
     * @return 当前客户端
     */
    public SoapClient header(String name, String value) {
        if (name != null && !name.isBlank() && value != null && !value.isBlank()) {
            headers.put(name, value);
        }
        return this;
    }

    /**
     * 设置单次请求超时。
     *
     * @param timeout 超时，null 时保持当前值（默认 {@link ChannelHttp#DEFAULT_TIMEOUT}）
     * @return 当前客户端
     */
    public SoapClient timeout(Duration timeout) {
        if (timeout != null) {
            this.timeout = timeout;
        }
        return this;
    }

    /**
     * 当前 SOAP 版本。
     *
     * <p>调用方自己拼信封时（{@code request.envelope(client.soapVersion())}）需要它，
     * 保证报文里的信封命名空间与实际发出的协议头一致。</p>
     *
     * @return SOAP 版本
     */
    public SoapVersion soapVersion() {
        return soapVersion;
    }

    /**
     * 便捷重载：在 lambda 里写完报文并直接发出。
     *
     * @param requestBuilder 报文构建器回调，不能为 null
     * @return 调用结果
     */
    public SoapResponse send(Consumer<SoapRequest.Builder> requestBuilder) {
        if (requestBuilder == null) {
            throw new IllegalArgumentException("SOAP 报文构建器不能为空");
        }
        SoapRequest.Builder builder = SoapRequest.builder();
        requestBuilder.accept(builder);
        return send(builder.build());
    }

    /**
     * 发送一次 SOAP 调用。
     *
     * <p>失败语义按 SOAP 协议分层，调用方按需捕获：</p>
     * <ul>
     *   <li>上游回了 {@code soap:Fault}（通常是 HTTP 500）→ {@link SoapFaultException}，
     *   里面带 {@code faultcode} / {@code faultstring} / {@code detail}；</li>
     *   <li>非 2xx 且报文不是 Fault（网关错误页、鉴权失败等）→ {@link ChannelHttpException}，
     *   带真实状态码与响应体摘要；</li>
     *   <li>连不上、超时、被中断 → {@link ChannelHttpException}，状态码 0。</li>
     * </ul>
     *
     * <p>2xx 但报文不是合法 XML 时也抛 {@link ChannelHttpException}：那种响应无法按 SOAP
     * 取值，当作上游异常比返回一个取不到值的空结果更诚实。</p>
     *
     * @param request 请求报文
     * @return 调用结果（原始报文 + DOM）
     * @throws SoapFaultException   上游返回 SOAP Fault
     * @throws ChannelHttpException 网络失败、非 2xx、或响应不是合法 XML
     */
    public SoapResponse send(SoapRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("SOAP 请求不能为空");
        }
        String action = resolveAction(request.soapAction());
        Map<String, String> requestHeaders = new LinkedHashMap<>(headers);
        requestHeaders.put(HEADER_CONTENT_TYPE, soapVersion.contentType(action));
        if (soapVersion.usesSoapActionHeader()) {
            // SOAP 1.1 规范要求该头必须存在；没有动作时给空串（带引号），而不是省略。
            requestHeaders.put(HEADER_SOAP_ACTION, quote(action));
        }
        String label = "SOAP " + url;
        HttpResponse<String> response = ChannelHttp.postRaw(url, request.envelope(soapVersion), requestHeaders, timeout);
        return toResult(response, label);
    }

    /**
     * 把 HTTP 响应翻译成调用结果或异常。
     *
     * @param response 原始响应
     * @param label    请求标识，用于异常信息
     * @return 调用结果
     */
    private static SoapResponse toResult(HttpResponse<String> response, String label) {
        int status = response.statusCode();
        String rawBody = response.body();
        boolean failedStatus = status < 200 || status >= 300;
        if (rawBody == null || rawBody.isBlank()) {
            if (failedStatus) {
                throw new ChannelHttpException(ChannelHttp.CODE_UPSTREAM_ERROR, status,
                        "SOAP 上游返回非 2xx 且响应体为空: " + label + " -> " + status, null);
            }
            return new SoapResponse(status, rawBody, response.headers().map(), null);
        }
        Document document;
        try {
            document = SoapXml.parse(rawBody);
        } catch (ChannelHttpException e) {
            if (failedStatus) {
                throw new ChannelHttpException(ChannelHttp.CODE_UPSTREAM_ERROR, status,
                        "SOAP 上游返回非 2xx 且报文不是合法 XML: " + label + " -> " + status
                                + " " + ChannelHttp.truncate(rawBody), e);
            }
            throw e;
        }
        Element fault = SoapXml.findFault(document);
        if (fault != null) {
            throw SoapXml.toFaultException(fault, status, rawBody);
        }
        if (failedStatus) {
            throw new ChannelHttpException(ChannelHttp.CODE_UPSTREAM_ERROR, status,
                    "SOAP 上游返回非 2xx: " + label + " -> " + status + " " + ChannelHttp.truncate(rawBody), null);
        }
        return new SoapResponse(status, rawBody, response.headers().map(), document);
    }

    /**
     * 动作取值：请求自带的优先，其次客户端默认值。
     *
     * @param requestAction 请求上的动作，可为 null
     * @return 最终动作，可能为 null
     */
    private String resolveAction(String requestAction) {
        if (requestAction != null && !requestAction.isBlank()) {
            return requestAction;
        }
        return soapAction;
    }

    /**
     * 把动作包成带引号的头值（SOAP 1.1 的 {@code SOAPAction} 要求引号，无动作时给空串）。
     *
     * @param action 动作 URI，可为 null
     * @return 带引号的头值
     */
    private static String quote(String action) {
        return "\"" + (action == null ? "" : action) + "\"";
    }
}
