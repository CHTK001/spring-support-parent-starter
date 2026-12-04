package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * Ollama Cloud 余额：官方 API Key 直查，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://ollama.com/api/balance}，鉴权
 * {@code Authorization: Bearer <ollama api key>}。</p>
 *
 * <p>响应结构未在真实 key 下实测，按 {@code balance/credits/data.balance}
 * 等常见字段探测；可用「自定义映射」覆盖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("ollama")
public class OllamaCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点
     */
    private static final String DEFAULT_URL = "https://ollama.com/api/balance";

    /**
     * 候选余额表达式
     */
    private static final List<String> EXPRESSIONS = List.of(
            "$balance",
            "$data.balance",
            "$credits",
            "$data.credits");

    @Override
    protected String kind() {
        return "ollama";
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
