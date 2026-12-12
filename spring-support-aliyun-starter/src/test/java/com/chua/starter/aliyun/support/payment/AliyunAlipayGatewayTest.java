package com.chua.starter.aliyun.support.payment;

import com.chua.starter.aliyun.support.payment.dto.AliyunAlipayNotifyRequest;
import com.chua.starter.aliyun.support.payment.dto.AliyunAlipayPayNotifyPayload;
import com.chua.starter.aliyun.support.payment.dto.AliyunAlipayRefundNotifyPayload;
import com.chua.starter.aliyun.support.payment.spi.DefaultAliyunAlipayGateway;
import com.chua.starter.aliyun.support.properties.AliyunAlipayProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 支付宝异步通知验签门户测试：入口为网关 SPI 的 {@code verifyAndParsePayNotify} /
 * {@code verifyAndParseRefundNotify}。
 *
 * <p>沙箱实测：网关按请求表单的 {@code charset}（GBK）贴标通知，
 * 但签名实际按 UTF-8 字节计算，导致声明字符集验签失败。
 * 本测试以真实 RSA 签名钉住「声明优先、UTF-8 兜底」双路径（支付与退款共用），
 * 篡改报文必须仍被拒。</p>
 */
class AliyunAlipayGatewayTest {

    private static String publicKeyBase64;
    private static PrivateKey privateKey;

    @BeforeAll
    static void generateKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        PublicKey publicKey = keyPair.getPublic();
        privateKey = keyPair.getPrivate();
        publicKeyBase64 = Base64.getEncoder().encodeToString(publicKey.getEncoded());
    }

    private static Map<String, String> baseParams(String declaredCharset) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("app_id", "9021000162612793");
        params.put("auth_app_id", "9021000162612793");
        params.put("body", "alipay sandbox real pay resume");
        params.put("buyer_id", "2088722098234760");
        params.put("buyer_pay_amount", "0.01");
        params.put("charset", declaredCharset);
        params.put("fund_bill_list", "[{\"amount\":\"0.01\",\"fundChannel\":\"ALIPAYACCOUNT\"}]");
        params.put("gmt_create", "2026-12-12 16:43:30");
        params.put("gmt_payment", "2026-12-12 16:45:12");
        params.put("invoice_amount", "0.01");
        params.put("notify_id", "2026121201222164512134760509984309");
        params.put("notify_time", "2026-12-12 16:45:13");
        params.put("notify_type", "trade_status_sync");
        params.put("out_trade_no", "ORD1797063623728EF7D53");
        params.put("point_amount", "0.00");
        params.put("receipt_amount", "0.01");
        params.put("seller_id", "2088721098262551");
        params.put("subject", "支付宝沙盒真付款-续测");
        params.put("total_amount", "0.01");
        params.put("trade_no", "2026121222001434760510088983");
        params.put("trade_status", "TRADE_SUCCESS");
        params.put("version", "1.0");
        params.put("sign_type", "RSA2");
        return params;
    }

    private static Map<String, String> refundParams(String declaredCharset, String fundChange) {
        Map<String, String> params = baseParams(declaredCharset);
        params.put("out_biz_no", "REF17970662346743280C3");
        params.put("refund_fee", "0.01");
        params.put("gmt_refund", "2026-12-12 17:03:56");
        params.put("fund_change", fundChange);
        return params;
    }

    private static String sign(Map<String, String> params, java.nio.charset.Charset charset) throws Exception {
        Map<String, String> sorted = new TreeMap<>(params);
        sorted.remove("sign");
        sorted.remove("sign_type");
        StringBuilder content = new StringBuilder();
        for (Map.Entry<String, String> entry : sorted.entrySet()) {
            if (content.length() > 0) {
                content.append("&");
            }
            content.append(entry.getKey()).append("=").append(entry.getValue());
        }
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(privateKey);
        signature.update(content.toString().getBytes(charset));
        return Base64.getEncoder().encodeToString(signature.sign());
    }

    private static AliyunAlipayProperties properties() {
        AliyunAlipayProperties properties = new AliyunAlipayProperties();
        properties.setAlipayPublicKey(publicKeyBase64);
        properties.setCharset("UTF-8");
        properties.setSignType("RSA2");
        return properties;
    }

    @Test
    void utf8DeclaredAndUtf8SignedPasses() throws Exception {
        Map<String, String> params = baseParams("UTF-8");
        params.put("sign", sign(params, StandardCharsets.UTF_8));
        AliyunAlipayPayNotifyPayload payload = new DefaultAliyunAlipayGateway()
                .verifyAndParsePayNotify(properties(), new AliyunAlipayNotifyRequest(params));
        assertEquals("ORD1797063623728EF7D53", payload.orderNo());
        assertEquals("TRADE_SUCCESS", payload.tradeStatus());
    }

    @Test
    void gbkDeclaredButUtf8SignedPassesViaFallback() throws Exception {
        Map<String, String> params = baseParams("GBK");
        params.put("sign", sign(params, StandardCharsets.UTF_8));
        AliyunAlipayPayNotifyPayload payload = new DefaultAliyunAlipayGateway()
                .verifyAndParsePayNotify(properties(), new AliyunAlipayNotifyRequest(params));
        assertEquals("ORD1797063623728EF7D53", payload.orderNo());
        assertEquals("2026121222001434760510088983", payload.tradeNo());
    }

    @Test
    void gbkDeclaredAndGbkSignedPassesViaDeclaredCharset() throws Exception {
        Map<String, String> params = baseParams("GBK");
        params.put("sign", sign(params, java.nio.charset.Charset.forName("GBK")));
        AliyunAlipayPayNotifyPayload payload = new DefaultAliyunAlipayGateway()
                .verifyAndParsePayNotify(properties(), new AliyunAlipayNotifyRequest(params));
        assertEquals("ORD1797063623728EF7D53", payload.orderNo());
    }

    @Test
    void tamperedAmountRejectedEvenWithFallback() throws Exception {
        Map<String, String> params = baseParams("GBK");
        params.put("sign", sign(params, StandardCharsets.UTF_8));
        params.put("total_amount", "999.00");
        DefaultAliyunAlipayGateway gateway = new DefaultAliyunAlipayGateway();
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> gateway.verifyAndParsePayNotify(properties(), new AliyunAlipayNotifyRequest(params)));
        assertTrue(error.getMessage().contains("验签失败"));
    }

    @Test
    void refundNotifyGbkDeclaredUtf8SignedParsesRefundFields() throws Exception {
        Map<String, String> params = refundParams("GBK", "Y");
        params.put("sign", sign(params, StandardCharsets.UTF_8));
        AliyunAlipayRefundNotifyPayload payload = new DefaultAliyunAlipayGateway()
                .verifyAndParseRefundNotify(properties(), new AliyunAlipayNotifyRequest(params));
        assertEquals("REF17970662346743280C3", payload.refundNo());
        assertEquals("0.01", payload.refundFee().toPlainString());
        assertEquals("Y", payload.fundChange());
        assertEquals("ORD1797063623728EF7D53", payload.orderNo());
    }

    @Test
    void refundNotifyTamperedFeeRejected() throws Exception {
        Map<String, String> params = refundParams("GBK", "Y");
        params.put("sign", sign(params, StandardCharsets.UTF_8));
        params.put("refund_fee", "999.00");
        DefaultAliyunAlipayGateway gateway = new DefaultAliyunAlipayGateway();
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> gateway.verifyAndParseRefundNotify(properties(), new AliyunAlipayNotifyRequest(params)));
        assertTrue(error.getMessage().contains("验签失败"));
    }
}
