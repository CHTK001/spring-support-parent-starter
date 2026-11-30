package com.chua.starter.common.support.http;

import com.chua.common.support.network.invoker.InvocationRequest;
import com.chua.common.support.network.invoker.Invoker;
import com.chua.common.support.spi.annotations.Spi;

import java.net.http.HttpResponse;

/**
 * HTTP 客户端协议的 {@link Invoker} 实现：直接式调用，{@link HttpCall} 进、{@link HttpResult} 出。
 *
 * <p><b>与 {@code HttpInvoker} 的分工</b>：</p>
 * <ul>
 *   <li>{@code HttpInvoker}（utils 层）— <b>声明式</b>：注解接口 → 动态代理，
 *       由 {@code HttpApiFactory} 解析 {@code @GetMapping} 等注解；</li>
 *   <li>{@code HttpClientInvoker}（本类）— <b>直接式</b>：调用方自己给出方法、地址、头与体，
 *       网关探测、回调重放、一次性的上游调用不需要先写一个接口。</li>
 * </ul>
 *
 * <p>传输层复用 {@link ChannelHttp}：与渠道客户端、SOAP 共用同一套 {@code java.net.http.HttpClient}、
 * 超时与异常口径，不引入第二套 HTTP 栈。非 2xx 不抛异常（结果里带状态码），
 * 只有网络失败/中断才抛 {@link ChannelHttpException}。</p>
 *
 * <p>SPI 名称为 {@code "httpclient"}，order 为负值：它只做直接式调用，不参与
 * {@code InvokerFactory.getInvoker()} 对声明式默认实现的选择。</p>
 *
 * @author CH
 * @since 4.0.0.56
 * @see HttpCall
 * @see HttpResult
 * @see ChannelHttp#send(String, String, String, java.util.Map, java.time.Duration)
 */
@Spi(value = "httpclient", order = -20)
public class HttpClientInvoker implements Invoker {

    /**
     * 只接受 {@link HttpCall}。
     *
     * @param request 请求对象
     * @return true 表示是 HTTP 直接式调用请求
     */
    @Override
    public boolean supports(InvocationRequest request) {
        return request instanceof HttpCall;
    }

    /**
     * 发送一次 HTTP 请求。
     *
     * @param request 请求对象，必须是 {@link HttpCall}
     * @return {@link HttpResult}
     * @throws IllegalArgumentException 请求类型不对
     * @throws ChannelHttpException     网络失败或请求被中断
     */
    @Override
    public Object invoke(InvocationRequest request) {
        if (!(request instanceof HttpCall call)) {
            throw new IllegalArgumentException("HttpClientInvoker 只接受 HttpCall，实际: "
                    + (request == null ? "null" : request.getClass().getName()));
        }
        HttpResponse<String> response = ChannelHttp.send(call.method(), call.url(), call.body(),
                call.headers(), call.timeout());
        return new HttpResult(response.statusCode(), response.headers().map(), response.body());
    }
}
