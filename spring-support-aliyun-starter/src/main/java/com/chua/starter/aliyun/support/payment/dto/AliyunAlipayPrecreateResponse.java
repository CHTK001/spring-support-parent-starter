package com.chua.starter.aliyun.support.payment.dto;

/**
 * 支付宝面对面扫码预下单（alipay.trade.precreate）响应。
 *
 * @param success     是否成功
 * @param qrCode      扫码内容（code_url），用户用支付宝「扫一扫」完成付款
 * @param tradeNo     支付宝交易号
 * @param message     返回信息
 * @param rawResponse 原始报文
 * @author CH
 * @since 4.0.0.51
 */
public record AliyunAlipayPrecreateResponse(
        boolean success,
        String qrCode,
        String tradeNo,
        String message,
        String rawResponse
) {
}
