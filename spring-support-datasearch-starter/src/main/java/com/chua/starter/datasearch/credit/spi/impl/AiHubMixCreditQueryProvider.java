package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * AiHubMix 余额：官方 API Key 直查，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://aihubmix.com/dashboard/billing/remain}，鉴权
 * {@code Authorization: Bearer <key>}（部分部署用 {@code sk-} key）。</p>
 *
 * <p>响应结构未在真实 key 下实测，按 {@code remain/bdata/balance} 探测；
 * 可用「自定义映射」覆盖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("aihubmix")
public class AiHubMixCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点
     */
    private static final String DEFAULT_URL = "https://aihubmix.com/dashboard/billing/remain";

    /**
     * 候选余额表达式
     */
    private static final List<String> EXPRESSIONS = List.of(
            "$remain",
            "$data.remain",
            "$balance",
            "$data.balance");

    @Override
    protected String kind() {
        return "aihubmix";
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
