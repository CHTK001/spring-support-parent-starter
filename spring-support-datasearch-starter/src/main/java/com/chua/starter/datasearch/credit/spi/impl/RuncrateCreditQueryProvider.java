package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.starter.datasearch.credit.model.BalancePart;
import com.chua.starter.datasearch.credit.model.CreditQuery;
import com.chua.starter.datasearch.credit.model.CreditResult;
import com.chua.starter.datasearch.credit.spi.CreditQueryProvider;
import com.chua.starter.datasearch.credit.support.CreditHttp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runcrate 余额读数（{@code https://api.runcrate.ai}）。
 *
 * <p>Runcrate 是 OpenAI 兼容的 GPU / 推理网关，鉴权为 {@code Authorization: Bearer rc_…}。
 * 官方余额端点（2026-12-10 真实 Key 实测 200）：</p>
 *
 * <pre>
 * GET /v1/credits
 * {
 *   "data": {
 *     "label": "8daf3b4b-…",
 *     "usage": 0,
 *     "limit": null,
 *     "is_provisioning_key": false,
 *     "limit_remaining": null,
 *     "is_free_tier": false,
 *     "rate_limit": { "requests": null, "interval": "1m" }
 *   },
 *   "credits": { "balance": 0, "currency": "USD" }
 * }
 * </pre>
 *
 * <p>读数分段：「余额」（{@code credits.balance}，币种取 {@code credits.currency}）是
 * 余额语义（parts[0]）；{@code data.usage} 为累计已用、{@code data.limit} 为额度上限
 * （未设上限时为 null），都只作为附加段展示，不顶替余额。</p>
 *
 * @author CH
 * @since 4.0.0.64
 */
@Spi("runcrate")
public class RuncrateCreditQueryProvider implements CreditQueryProvider {

    /**
     * 实现标识
     */
    static final String NAME = "runcrate";

    /**
     * 官方 API 根地址（供应商行未配上游地址时使用）
     */
    private static final String DEFAULT_BASE = "https://api.runcrate.ai";

    /**
     * 余额端点
     */
    private static final String CREDITS_PATH = "/v1/credits";

    /**
     * 缺省币种
     */
    private static final String DEFAULT_CURRENCY = "USD";

    /**
     * 响应映射器
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String name() {
        return NAME;
    }

    /**
     * 查 Runcrate 余额。
     *
     * <p>鉴权为渠道 Key 的 Bearer；地址缺省取官方根地址，供应商行可用
     * {@code extra.credit_url} 覆盖。</p>
     *
     * @param query 请求
     * @return 结果；查不到时 error 有值
     */
    @Override
    public CreditResult query(CreditQuery query) {
        if (blank(query.getToken())) {
            return CreditResult.fail(NAME, "缺少 Runcrate API Key：请在渠道凭据或「余额密钥」里配置后重试");
        }
        String base = apiBase(query);
        String url = CreditHttp.join(base, CREDITS_PATH);
        String body;
        try {
            body = CreditHttp.fetch(request(query, url), url);
        } catch (RuntimeException e) {
            return CreditResult.fail(NAME, "余额接口请求失败：" + e.getMessage());
        }
        try {
            JsonNode root = MAPPER.readTree(body);
            JsonNode credits = root.path("credits");
            JsonNode data = root.path("data");
            BigDecimal balance = decimal(credits.path("balance"));
            if (balance == null) {
                return CreditResult.fail(NAME, "余额接口未返回 credits.balance");
            }
            String currency = text(credits, "currency");
            if (currency == null) {
                currency = DEFAULT_CURRENCY;
            }
            BigDecimal usage = decimal(data.path("usage"));
            BigDecimal limit = decimal(data.path("limit"));
            List<BalancePart> parts = new ArrayList<>(3);
            parts.add(part("余额", balance, currency));
            if (usage != null) {
                parts.add(part("累计已用", usage, currency));
            }
            if (limit != null) {
                parts.add(part("额度上限", limit, currency));
            }
            Map<String, Object> extra = new LinkedHashMap<>(8);
            extra.put("mode", NAME);
            extra.put("currency", currency);
            Boolean freeTier = boolOf(data.path("is_free_tier"));
            if (freeTier != null) {
                extra.put("is_free_tier", freeTier);
            }
            BigDecimal remain = decimal(data.path("limit_remaining"));
            if (remain != null) {
                extra.put("limit_remaining", remain);
            }
            String label = text(data, "label");
            if (label != null) {
                extra.put("key_label", label);
            }
            JsonNode rateLimit = data.path("rate_limit");
            Long rpm = longOf(rateLimit.path("requests"));
            if (rpm != null) {
                extra.put("rate_limit_requests", rpm);
            }
            String interval = text(rateLimit, "interval");
            if (interval != null) {
                extra.put("rate_limit_interval", interval);
            }
            CreditResult result = CreditResult.ok(NAME, parts, body);
            result.setExtra(extra);
            return result;
        } catch (IOException | RuntimeException e) {
            return CreditResult.fail(NAME, "余额响应解析失败：" + e.getMessage());
        }
    }

    /**
     * 推断 API 根地址：供应商行的上游地址可能是 {@code https://api.runcrate.ai}、
     * {@code https://api.runcrate.ai/v1} 或 {@code /openai/v1}，都归一到根。
     *
     * @param query 请求
     * @return API 根地址
     */
    private static String apiBase(CreditQuery query) {
        String url = query.getUrl();
        if (url == null || url.isBlank()) {
            return DEFAULT_BASE;
        }
        String text = url.trim();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        for (String suffix : new String[]{"/openai/v1", "/api/v1", "/v1"}) {
            if (text.endsWith(suffix)) {
                text = text.substring(0, text.length() - suffix.length());
                break;
            }
        }
        return text.isBlank() ? DEFAULT_BASE : text;
    }

    /**
     * 组装请求：GET + Bearer 令牌 + 透传自定义头。
     *
     * @param query 原始请求
     * @param url   完整地址
     * @return 余额请求
     */
    private static CreditQuery request(CreditQuery query, String url) {
        CreditQuery request = new CreditQuery();
        request.setKind(query.getKind());
        request.setProviderId(query.getProviderId());
        request.setUrl(url);
        request.setOriginUrl(query.getOriginUrl());
        request.setMethod("GET");
        request.setToken(query.getToken());
        request.setTokenHeader(query.getTokenHeader());
        request.setProxy(query.getProxy());
        if (query.getHeaders() != null) {
            for (Map.Entry<String, String> entry : query.getHeaders().entrySet()) {
                request.header(entry.getKey(), entry.getValue());
            }
        }
        return request;
    }

    /**
     * 组装一段读数。
     *
     * @param label    段名
     * @param amount   金额
     * @param currency 币种
     * @return 读数
     */
    private static BalancePart part(String label, BigDecimal amount, String currency) {
        BalancePart part = new BalancePart();
        part.setLabel(label);
        part.setAmount(amount);
        part.setCurrency(currency);
        return part;
    }

    /**
     * 金额节点 → BigDecimal。
     *
     * @param node 节点
     * @return 金额；缺失或非法为 null
     */
    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isNull() || !node.isValueNode()) {
            return null;
        }
        try {
            return new BigDecimal(node.asText().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 整型节点 → Long。
     *
     * @param node 节点
     * @return 数值；缺失或非法为 null
     */
    private static Long longOf(JsonNode node) {
        if (node == null || node.isNull() || !node.isValueNode()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asLong();
        }
        try {
            return Long.valueOf(node.asText().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 布尔节点 → Boolean。
     *
     * @param node 节点
     * @return 布尔值；缺失为 null
     */
    private static Boolean boolOf(JsonNode node) {
        return node != null && node.isBoolean() ? node.asBoolean() : null;
    }

    /**
     * 文本节点 → 文本。
     *
     * @param node 节点
     * @param key  键
     * @return 文本；缺失或空为 null
     */
    private static String text(JsonNode node, String key) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.path(key);
        if (!value.isTextual()) {
            return null;
        }
        String text = value.asText().trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * 空判断。
     *
     * @param text 文本
     * @return 为空为 true
     */
    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }
}
