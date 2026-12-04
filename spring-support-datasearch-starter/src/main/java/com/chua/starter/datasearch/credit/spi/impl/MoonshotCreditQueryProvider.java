package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * Moonshot / Kimi 余额：官方 API Key 直查，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://api.moonshot.cn/v1/users/me/balance}，鉴权
 * {@code Authorization: Bearer <sk-Key>}；国际站可把余额地址改成
 * {@code https://api.moonshot.ai/v1/users/me/balance}。</p>
 *
 * <p>响应结构未在真实 key 下实测：按 {@code data.available_balance} 优先探测，
 * 失败时回落到赠送/现金余额与通用字段；可用「自定义映射」覆盖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("moonshot")
public class MoonshotCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点（国内站）
     */
    private static final String DEFAULT_URL = "https://api.moonshot.cn/v1/users/me/balance";

    /**
     * 候选余额表达式
     */
    private static final List<String> EXPRESSIONS = List.of(
            "¥data.available_balance",
            "¥data.voucher_balance; ¥data.cash_balance",
            "¥data.balance",
            "¥balance");

    @Override
    protected String kind() {
        return "moonshot";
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
