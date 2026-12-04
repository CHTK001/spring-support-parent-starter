package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * CommandCode 余额：官方 API Key 直查，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://api.commandcode.ai/alpha/billing/credits}，鉴权
 * {@code Authorization: Bearer <key>}。</p>
 *
 * <p>响应结构未在真实 key 下实测，按 {@code credits/balance/data.*} 探测；
 * 可用「自定义映射」覆盖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("commandcode")
public class CommandCodeCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点
     */
    private static final String DEFAULT_URL = "https://api.commandcode.ai/alpha/billing/credits";

    /**
     * 候选余额表达式
     */
    private static final List<String> EXPRESSIONS = List.of(
            "$credits",
            "$data.credits",
            "$balance",
            "$data.balance");

    @Override
    protected String kind() {
        return "commandcode";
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
