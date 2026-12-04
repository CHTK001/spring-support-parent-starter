package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * Grok CLI 额度：CLI 会话令牌直查，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://cli-chat-proxy.grok.com/v1/billing?format=credits}，
 * 鉴权为 Grok CLI 的登录会话令牌；属于「一次登录、长期复用」模式。</p>
 *
 * <p>响应结构未实测，按 {@code credits/balance/data.*} 探测；
 * 可用「自定义映射」覆盖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("grok-cli")
public class GrokCliCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点
     */
    private static final String DEFAULT_URL = "https://cli-chat-proxy.grok.com/v1/billing?format=credits";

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
        return "grok-cli";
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
