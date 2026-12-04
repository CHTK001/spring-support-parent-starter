package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * StepFun（阶跃星辰）余额：官方 API Key 直查账户接口，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://api.stepfun.com/v1/accounts}，鉴权
 * {@code Authorization: Bearer <key>}；返回 prepaid 账户的
 * {@code balance}、{@code total_cash_balance}、{@code total_voucher_balance}。</p>
 *
 * <p>2026-12-04 真实 key 实测：200，balance=-0.05、cash=0、voucher=0。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("stepfun")
public class StepFunCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点
     */
    private static final String DEFAULT_URL = "https://api.stepfun.com/v1/accounts";

    /**
     * 候选余额表达式
     */
    private static final List<String> EXPRESSIONS = List.of(
            "¥balance; ¥total_cash_balance; ¥total_voucher_balance",
            "¥balance",
            "¥total_cash_balance",
            "¥data.balance");

    @Override
    protected String kind() {
        return "stepfun";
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
