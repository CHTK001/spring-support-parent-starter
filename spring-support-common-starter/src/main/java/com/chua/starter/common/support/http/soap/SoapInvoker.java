package com.chua.starter.common.support.http.soap;

import com.chua.common.support.network.invoker.InvocationRequest;
import com.chua.common.support.network.invoker.Invoker;
import com.chua.common.support.spi.annotations.Spi;

import java.util.Objects;

/**
 * SOAP 协议的 {@link Invoker} 实现：直接式调用，{@link SoapRequest} 进、{@link SoapResponse} 出。
 *
 * <p><b>为什么只提供直接式调用</b>：SOAP Body 的根元素必须落在 WSDL 声明的
 * {@code targetNamespace} 上，operation 的本地名也要与 {@code wsdl:operation} 一致；
 * 本项目的注解契约（{@code @RemoteService} / {@code @RemoteMethod}）没有命名空间字段，
 * 用方法名猜一个命名空间只会换来上游 {@code 500 + soap:Fault}。与其提供一个「看起来能代理、
 * 实际调不通」的实现，不如明确：SOAP 走 {@link #invoke(InvocationRequest)}，报文由调用方给出。
 * 声明式入口 {@code create/createNew} 因此继承默认实现，调用时抛
 * {@link UnsupportedOperationException} 并提示改用 {@code invoke}。</p>
 *
 * <p><b>端点归属</b>：地址、SOAP 版本、默认动作与超时属于端点，由 {@link SoapClient} 持有；
 * 报文只描述动作与 Body（见 {@link SoapRequest}）。SPI 默认实例没有端点，只用于
 * 按名称取实现与能力探测；真正调用前必须用 {@link #create(String)} 或
 * {@link #of(SoapClient)} 绑定端点，否则 {@code invoke} 抛 {@link IllegalStateException}。</p>
 *
 * <p>SPI 名称为 {@code "soap"}，order 为负值：它只做直接式调用，不参与
 * {@code InvokerFactory.getInvoker()} 对声明式默认实现的选择。</p>
 *
 * <pre>{@code
 * SoapInvoker invoker = SoapInvoker.create("http://host/ws/Weather");
 * SoapResponse response = (SoapResponse) invoker.invoke(
 *         SoapRequest.builder().operation("urn:Weather", "Query").parameter("city", "杭州").build());
 * }</pre>
 *
 * @author CH
 * @since 4.0.0.56
 * @see SoapClient
 * @see SoapRequest
 * @see SoapResponse
 */
@Spi(value = "soap", order = -10)
public final class SoapInvoker implements Invoker {

    /**
     * 绑定的 SOAP 客户端；SPI 默认实例为 null。
     */
    private final SoapClient client;

    /**
     * SPI 构造：不绑定端点，只用于按名称取实现与能力探测。
     */
    public SoapInvoker() {
        this(null);
    }

    /**
     * 绑定客户端创建调用器。
     *
     * @param client SOAP 客户端，可为 null（表示未绑定端点）
     */
    private SoapInvoker(SoapClient client) {
        this.client = client;
    }

    /**
     * 绑定端点创建调用器。
     *
     * @param endpoint 目标端点地址
     * @return 调用器
     * @throws IllegalArgumentException 地址为空
     */
    public static SoapInvoker create(String endpoint) {
        return new SoapInvoker(SoapClient.create(endpoint));
    }

    /**
     * 绑定已配置的客户端创建调用器。
     *
     * @param client SOAP 客户端，不能为 null
     * @return 调用器
     */
    public static SoapInvoker of(SoapClient client) {
        return new SoapInvoker(Objects.requireNonNull(client, "SOAP 客户端不能为空"));
    }

    /**
     * 当前绑定的客户端。
     *
     * @return 客户端，SPI 默认实例返回 null
     */
    public SoapClient client() {
        return client;
    }

    /**
     * 只接受 {@link SoapRequest}。
     *
     * @param request 请求对象
     * @return true 表示是 SOAP 请求
     */
    @Override
    public boolean supports(InvocationRequest request) {
        return request instanceof SoapRequest;
    }

    /**
     * 发送一次 SOAP 调用。
     *
     * @param request 请求对象，必须是 {@link SoapRequest}
     * @return {@link SoapResponse}
     * @throws IllegalArgumentException 请求类型不对
     * @throws IllegalStateException    未绑定端点
     * @throws SoapFaultException       上游返回 SOAP Fault
     * @throws com.chua.starter.common.support.http.ChannelHttpException
     *                                  网络失败或非 2xx 且不是 Fault
     */
    @Override
    public Object invoke(InvocationRequest request) {
        return send(request);
    }

    /**
     * 发送一次 SOAP 调用（强类型入口）。
     *
     * @param request 请求对象，必须是 {@link SoapRequest}
     * @return 调用结果
     * @throws IllegalArgumentException 请求类型不对
     * @throws IllegalStateException    未绑定端点
     */
    public SoapResponse send(InvocationRequest request) {
        if (!(request instanceof SoapRequest soapRequest)) {
            throw new IllegalArgumentException("SoapInvoker 只接受 SoapRequest，实际: "
                    + (request == null ? "null" : request.getClass().getName()));
        }
        if (client == null) {
            throw new IllegalStateException("SOAP Invoker 未绑定端点: 请用 SoapInvoker.create(endpoint) "
                    + "或 SoapInvoker.of(client) 创建调用器");
        }
        return client.send(soapRequest);
    }
}
