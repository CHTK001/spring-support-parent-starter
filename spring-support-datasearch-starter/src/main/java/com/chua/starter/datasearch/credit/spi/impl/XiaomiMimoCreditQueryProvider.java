package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * 小米 MiMo 平台余额：官方 API Key 直查，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://api.xiaomimimo.com/v1/platform/balance}，鉴权
 * {@code Authorization: Bearer <key>}。</p>
 *
 * <p>响应结构未在真实 key 下实测，按 {@code data.balance/balance/available_balance}
 * 探测；可用「自定义映射」覆盖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("xiaomi-mimo")
public class XiaomiMimoCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点
     */
    private static final String DEFAULT_URL = "https://api.xiaomimimo.com/v1/platform/balance";

    /**
     * 候选余额表达式
     */
    private static final List<String> EXPRESSIONS = List.of(
            "¥data.balance",
            "¥data.available_balance",
            "¥balance",
            "¥available_balance");

    @Override
    protected String kind() {
        return "xiaomi-mimo";
    }

    @Override
    protected String defaultUrl() {
        return DEFAULT_URL;
    }

    @Override
    protected List<String> expressions() {
        return EXPRESSIONS;
    }
}
