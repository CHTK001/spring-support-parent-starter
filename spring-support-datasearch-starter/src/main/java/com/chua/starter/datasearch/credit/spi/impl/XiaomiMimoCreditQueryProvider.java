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
     * 候选余额表达式：官方返回 balance_infos[0] 下的 total_available（总可用）
     * 与 gift_balance（赠送余额），字段为字符串数值
     */
    private static final List<String> EXPRESSIONS = List.of(
            "¥balance_infos.0.total_available; ¥balance_infos.0.gift_balance",
            "¥balance_infos.0.total_available",
            "¥data.balance",
            "¥balance");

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
