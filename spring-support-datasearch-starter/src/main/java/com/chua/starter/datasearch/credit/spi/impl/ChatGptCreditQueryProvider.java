package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * ChatGPT 用量/额度：会话令牌直查，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://chatgpt.com/backend-api/wham/usage}，需要登录会话
 * 的 {@code accessToken} 与 {@code chatgpt-account-id}（或 Cookie）；属于
 * 「一次登录、长期复用」模式，不是开发者 key。</p>
 *
 * <p>响应结构未实测，按 {@code total_remaining/remaining/data.*} 探测；
 * 可用「自定义映射」覆盖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("chatgpt")
public class ChatGptCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点
     */
    private static final String DEFAULT_URL = "https://chatgpt.com/backend-api/wham/usage";

    /**
     * 候选余额表达式
     */
    private static final List<String> EXPRESSIONS = List.of(
            "$total_remaining",
            "$remaining",
            "$data.total_remaining",
            "$data.remaining");

    @Override
    protected String kind() {
        return "chatgpt";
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
