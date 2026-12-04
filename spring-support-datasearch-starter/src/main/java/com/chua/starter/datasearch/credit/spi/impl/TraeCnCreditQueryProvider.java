package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;

import java.util.List;

/**
 * Trae CN 签到积分：会话令牌直查，不需要浏览器登录。
 *
 * <p>端点 {@code GET https://api.trae.cn/trae/api/v2/ug/checkin_credits}，
 * 鉴权为登录会话（{@code Authorization} 或 Cookie，视站点要求）。令牌需要
 * 用户从已登录会话复制，属于「一次登录、长期复用」模式。</p>
 *
 * <p>响应结构未实测，按 {@code data.credits/credits/balance} 探测；
 * 可用「自定义映射」覆盖。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Spi("trae-cn")
public class TraeCnCreditQueryProvider extends AbstractApiKeyBalanceQueryProvider {

    /**
     * 默认余额端点
     */
    private static final String DEFAULT_URL = "https://api.trae.cn/trae/api/v2/ug/checkin_credits";

    /**
     * 候选余额表达式
     */
    private static final List<String> EXPRESSIONS = List.of(
            "¥data.credits",
            "¥data.balance",
            "¥credits",
            "¥balance");

    @Override
    protected String kind() {
        return "trae-cn";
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
