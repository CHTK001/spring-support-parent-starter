package com.chua.starter.pay.support;

import com.chua.payment.spi.PaymentChannel;
import com.chua.payment.spi.PaymentChannelConfig;
import com.chua.payment.spi.PaymentChannels;
import com.chua.payment.spi.QrCodeResult;
import com.chua.payment.spi.request.PaymentRequest;
import com.chua.payment.spi.request.RefundRequest;
import com.chua.payment.spi.result.PaymentResult;
import com.chua.payment.spi.result.RefundResult;

import java.util.Set;

/**
 * 支付通道门面（Spring 封装层）。
 *
 * <p>宿主注入本门面即可按渠道名/类型取 utils 层支付 SPI 实现并执行收单四件套；
 * 门面本身不实现任何渠道协议、不持有订单与余额业务，也不做配置存取——
 * 通道配置由调用方（业务模块）从自己的台账组装成 {@link PaymentChannelConfig} 后传入。
 * 这样 utils 保持纯 Java、spring-support 只做装配、spring-api 保留复杂业务。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class PaymentChannelFacade {

    /**
     * 已注册的支付通道别名（大写）。
     *
     * @return 别名集合
     */
    public Set<String> extensions() {
        return PaymentChannels.extensions();
    }

    /**
     * 是否已注册支持该渠道类型/子类型。
     *
     * @param channelType    渠道类型，如 WECHAT、ALIPAY、QQ、UNIONPAY、JDPAY、PAYPAL、WALLET
     * @param channelSubType 渠道子类型，如 NATIVE、JSAPI、WEB
     * @return 支持则 true
     */
    public boolean supports(String channelType, String channelSubType) {
        return PaymentChannels.supports(channelType, channelSubType);
    }

    /**
     * 按渠道类型/子类型取实现（未注册抛明确异常）。
     *
     * @param channelType    渠道类型
     * @param channelSubType 渠道子类型
     * @return 通道实现
     */
    public PaymentChannel channel(String channelType, String channelSubType) {
        return PaymentChannels.channelOf(channelType, channelSubType);
    }

    /**
     * 按别名取实现。
     *
     * @param name 别名，如 wx、alipay、unionpay、jdpay、paypal、qq、wallet
     * @return 通道实现
     */
    public PaymentChannel byName(String name) {
        return PaymentChannels.get(name);
    }

    /**
     * 发起支付。
     *
     * @param config  通道配置
     * @param request 支付请求
     * @return 支付结果
     */
    public PaymentResult pay(PaymentChannelConfig config, PaymentRequest request) {
        return channel(config.channelType(), config.channelSubType()).pay(config, request);
    }

    /**
     * 查询支付结果。
     *
     * @param config  通道配置
     * @param orderNo 商户订单号
     * @return 查询结果
     */
    public PaymentResult query(PaymentChannelConfig config, String orderNo) {
        return channel(config.channelType(), config.channelSubType()).query(config, orderNo);
    }

    /**
     * 关闭订单。
     *
     * @param config  通道配置
     * @param orderNo 商户订单号
     * @return 关闭是否成功
     */
    public boolean close(PaymentChannelConfig config, String orderNo) {
        return channel(config.channelType(), config.channelSubType()).close(config, orderNo);
    }

    /**
     * 申请退款。
     *
     * @param config  通道配置
     * @param request 退款请求
     * @return 退款结果
     */
    public RefundResult refund(PaymentChannelConfig config, RefundRequest request) {
        return channel(config.channelType(), config.channelSubType()).refund(config, request);
    }

    /**
     * 查询退款结果。
     *
     * @param config  通道配置
     * @param request 退款请求
     * @return 退款查询结果
     */
    public RefundResult queryRefund(PaymentChannelConfig config, RefundRequest request) {
        return channel(config.channelType(), config.channelSubType()).queryRefund(config, request);
    }

    /**
     * 生成待支付订单扫码内容。
     *
     * @param config  通道配置
     * @param request 支付请求
     * @return 二维码结果
     */
    public QrCodeResult qrcode(PaymentChannelConfig config, PaymentRequest request) {
        return channel(config.channelType(), config.channelSubType()).qrcode(config, request);
    }
}
