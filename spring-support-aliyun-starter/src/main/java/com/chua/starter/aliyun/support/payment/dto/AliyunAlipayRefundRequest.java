package com.chua.starter.aliyun.support.payment.dto;

import java.math.BigDecimal;

/**
 * 支付宝退款请求
 *
 * @param orderNo 排序NO
 * @param refundNo 退税no
 * @param refundAmount Refundamount
 * @param reason ReasonMLmlml
 * @param notifyUrl 退款结果通知地址（可空，为空时不下发）
 *
 * @author CH
 * @since 4.0.0
 */
public record AliyunAlipayRefundRequest(
        String orderNo,
        String refundNo,
        BigDecimal refundAmount,
        String reason,
        String notifyUrl
) {

    /** 历史四参构造（无退款通知地址）。 */
    public AliyunAlipayRefundRequest(String orderNo, String refundNo, BigDecimal refundAmount, String reason) {
        this(orderNo, refundNo, refundAmount, reason, null);
    }
}

