package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * Mistral 余额：官方 API Key 直查预算接口，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://api.mistral.ai/v1/billing/budget}，鉴权
 * {@code Authorization: Bearer <key>}；另有 {@code /v1/billing/subscription}
 * 可查订阅额度，需要时把余额地址改成该端点并配表达式。</p>
 *
 * <p>响应结构未在真实 key 下实测，按 {@code amount/budget/balance} 等常见字段探测；
 * 可用「自定义映射」覆盖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("mistral")
public class MistralCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点
     */
    private static final String DEFAULT_URL = "https://api.mistral.ai/v1/billing/budget";

    /**
     * 候选余额表达式：budget 接口返回的是「预算 + 使用率」而非余额，
     * 优先取 Vibe 预算（免费额度），其次 API 预算；使用率按百分比展示
     */
    private static final List<String> EXPRESSIONS = List.of(
            "$vibe_budget.initial_budget; $vibe_budget.usage_percentage %",
            "$api_budget.initial_budget; $api_budget.usage_percentage %",
            "$initial_budget; $usage_percentage %",
            "$initial_budget");

    @Override
    protected String kind() {
        return "mistral";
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
