package com.chua.starter.aliyun.support.payment.dto;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 支付宝退款通知解析结果（退款结果异步通知，notify_type=trade_status_sync 且含 out_biz_no）。
 *
 * @param orderNo       商户订单号（out_trade_no）
 * @param tradeNo       支付宝交易号（trade_no）
 * @param appId         支付宝应用 ID（app_id）
 * @param sellerId      收款方 PID（seller_id）
 * @param refundNo      商户退款请求号（out_biz_no）
 * @param refundFee     退款金额（refund_fee）
 * @param gmtRefund     退款时间（gmt_refund）
 * @param fundChange    资金变化标志（fund_change：Y=已退款）
 * @param tradeStatus   交易状态（trade_status）
 * @param rawParams     通知原始参数
 * @author CH
 * @since 4.0.0
 */
public record AliyunAlipayRefundNotifyPayload(
        String orderNo,
        String tradeNo,
        String appId,
        String sellerId,
        String refundNo,
        BigDecimal refundFee,
        String gmtRefund,
        String fundChange,
        String tradeStatus,
        Map<String, String> rawParams) {
}
