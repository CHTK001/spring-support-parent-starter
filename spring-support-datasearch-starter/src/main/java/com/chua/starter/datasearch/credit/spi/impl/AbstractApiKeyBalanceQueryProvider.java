package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.starter.datasearch.credit.model.CreditQuery;
import com.chua.starter.datasearch.credit.model.CreditResult;
import com.chua.starter.datasearch.credit.spi.CreditQueryProvider;
import com.chua.starter.datasearch.credit.support.CreditExpressions;
import com.chua.starter.datasearch.credit.support.CreditHttp;

import java.util.List;

/**
 * API Key 直查余额的公共骨架：一个端点 + 一组候选表达式，全程不涉及浏览器。
 *
 * <p>子类只声明实现标识、默认端点与候选字段：显式配置了表达式时以配置为准，
 * 否则按候选顺序探测；全部失败时提示改用「自定义映射」，不臆造读数。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public abstract class AbstractApiKeyBalanceQueryProvider implements CreditQueryProvider {

    /**
     * 实现标识（与 {@code @Spi} 登记值一致）
     *
     * @return 标识
     */
    protected abstract String kind();

    /**
     * 默认余额端点
     *
     * @return 地址
     */
    protected abstract String defaultUrl();

    /**
     * 候选余额表达式（按顺序探测，第一条能解析的胜出）
     *
     * @return 表达式列表
     */
    protected abstract List<String> expressions();

    @Override
    public String name() {
        return kind();
    }

    @Override
    public CreditResult query(CreditQuery query) {
        try {
            String url = query.getUrl() == null || query.getUrl().isBlank()
                    ? defaultUrl() : query.getUrl().trim();
            String raw = CreditHttp.fetch(query, url);
            if (query.getExpression() != null && !query.getExpression().isBlank()) {
                CreditResult explicit = CreditExpressions.parse(query.getExpression(), raw, name(), query.getBilling());
                if (explicit.isOk()) {
                    explicit.setSource(name());
                }
                return explicit;
            }
            String lastError = null;
            for (String expression : expressions()) {
                CreditResult result = CreditExpressions.parse(expression, raw, name(), query.getBilling());
                if (result.isOk()) {
                    result.setSource(name());
                    return result;
                }
                lastError = result.getError();
            }
            return CreditResult.fail(name(), "未识别的余额响应结构，请改用「自定义映射」指定字段"
                    + (lastError == null ? "" : "；" + lastError));
        } catch (RuntimeException e) {
            return CreditResult.fail(name(), e.getMessage());
        }
    }
}
