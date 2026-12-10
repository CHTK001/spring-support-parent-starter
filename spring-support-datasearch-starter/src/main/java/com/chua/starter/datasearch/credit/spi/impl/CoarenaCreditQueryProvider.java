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
 * Coarena Model API 额度读数。
 *
 * <p>Coarena 是「电脑 / 手机操作」竞技场（coarena.ai），Model API 为 OpenAI 兼容
 * 网关：{@code https://coarena.ai/api/v1} 收 {@code Authorization: Bearer coa_…}。
 * 额度口径与别家不同——它不是现金钱包，而是<b>每日美元额度</b>：免费档每天给固定
 * 美元额度（如 1 USD），用满后回 402 {@code payment_required}；买了 credits 后
 * 全部模型可用，余额在 credits 端点。</p>
 *
 * <p>因此这里聚合三个官方端点（2026-12-09 真实 Key 实测，全部 200）：</p>
 * <ul>
 *   <li>{@code GET /api/v1/limits}——当日额度与今日用量：{@code data.usd_per_day}
 *       （每日额度）、{@code data.today.left_usd}（当日剩余）、{@code data.today.used_usd}
 *       （今日已用）、{@code data.today.resets_at}（重置时刻）、每分钟请求上限；</li>
 *   <li>{@code GET /api/v1/credits}——付费余额 {@code available_usd} 与套餐
 *       {@code plan}（免费档该端点可能不存在，查不到时按「无付费余额」处理）；</li>
 *   <li>{@code GET /api/v1/key}——本 Key 的用量兜底（{@code usage_today.used_usd}
 *       与 {@code limits.usd_per_day}），limits 端点不可用时用。</li>
 * </ul>
 *
 * <p>读数分段：「当日剩余额度 / 今日已用 / 付费余额」，前两段让页面按
 * 剩余 ÷ (剩余 + 已用) 画出当日额度进度条，第三段是付费钱包余额。</p>
 *
 * @author CH
 * @since 4.0.0.63
 */
@Spi("coarena")
public class CoarenaCreditQueryProvider implements CreditQueryProvider {

    /**
     * 实现标识
     */
    static final String NAME = "coarena";

    /**
     * 官方 API 根地址（供应商行未配上游地址时使用）
     */
    private static final String DEFAULT_BASE = "https://coarena.ai";

    /**
     * 当日额度与今日用量端点
     */
    private static final String LIMITS_PATH = "/api/v1/limits";

    /**
     * 付费余额与套餐端点
     */
    private static final String CREDITS_PATH = "/api/v1/credits";

    /**
     * 本 Key 用量端点（limits 不可用时的兜底）
     */
    private static final String KEY_PATH = "/api/v1/key";

    /**
     * 币种：Coarena 的额度与 credits 均按美元计
     */
    private static final String CURRENCY = "USD";

    /**
     * 响应映射器
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String name() {
        return NAME;
    }

    /**
     * 查 Coarena 当日额度与今日用量。
     *
     * <p>鉴权为渠道 Key 的 Bearer（CreditHttp 对 Authorization 头默认补 Bearer 前缀），
     * 地址缺省取官方根地址，供应商行可用 {@code extra.credit_url} 覆盖。</p>
     *
     * @param query 请求
     * @return 结果；查不到时 error 有值
     */
    @Override
    public CreditResult query(CreditQuery query) {
        if (blank(query.getToken())) {
            return CreditResult.fail(NAME, "缺少 Coarena API Key：请在渠道凭据或「余额密钥」里配置后重试");
        }
        String base = apiBase(query);
        Reading reading = readLimits(query, base);
        if (reading == null) {
            reading = readKey(query, base);
        }
        if (reading == null) {
            return CreditResult.fail(NAME,
                    "额度接口（" + LIMITS_PATH + "）与 Key 用量接口（" + KEY_PATH + "）都未返回数据");
        }
        Reading credits = readCredits(query, base);
        Map<String, Object> extra = new LinkedHashMap<>(10);
        extra.put("mode", NAME);
        if (reading.plan() != null) {
            extra.put("plan", reading.plan());
        }
        if (reading.limit() != null) {
            extra.put("usd_per_day", reading.limit());
        }
        if (reading.used() != null) {
            extra.put("used_usd", reading.used());
        }
        if (reading.requests() != null) {
            extra.put("requests_today", reading.requests());
        }
        if (reading.resetsAt() != null) {
            extra.put("resets_at", reading.resetsAt());
        }
        if (reading.rpm() != null) {
            extra.put("requests_per_minute", reading.rpm());
        }
        if (reading.concurrency() != null) {
            extra.put("concurrency", reading.concurrency());
        }
        if (credits != null && credits.available() != null) {
            extra.put("credits_available_usd", credits.available());
        }
        if (credits != null && credits.plan() != null) {
            extra.put("credits_plan", credits.plan());
        }
        // 「当日剩余」是余额语义（parts[0]），页面按 剩余 ÷ (剩余+已用) 画当日额度进度条；
        // 算不出剩余时（Key 用量兜底只给已用）不产出余额段，读数走 extra 的专属视图，
        // 不能把「已用」当余额摆进度条
        BigDecimal remain = reading.left();
        if (remain == null) {
            CreditResult result = CreditResult.okData(NAME, reading.raw());
            result.setExtra(extra);
            return result;
        }
        List<BalancePart> parts = new ArrayList<>(3);
        parts.add(part("当日剩余额度", remain));
        if (reading.used() != null) {
            parts.add(part("今日已用", reading.used()));
        }
        if (credits != null && credits.available() != null) {
            parts.add(part("付费余额", credits.available()));
        }
        CreditResult result = CreditResult.ok(NAME, parts, reading.raw());
        result.setExtra(extra);
        return result;
    }

    /**
     * 读当日额度端点：{@code GET {base}/api/v1/limits}。
     *
     * @param query 请求
     * @param base  API 根地址
     * @return 读数；端点失败或响应结构不符时返回 null
     */
    private Reading readLimits(CreditQuery query, String base) {
        try {
            String url = CreditHttp.join(base, LIMITS_PATH);
            String body = CreditHttp.fetch(request(query, url), url);
            JsonNode data = MAPPER.readTree(body).path("data");
            JsonNode today = data.path("today");
            BigDecimal limit = decimal(data.path("usd_per_day"));
            BigDecimal left = decimal(today.path("left_usd"));
            BigDecimal used = decimal(today.path("used_usd"));
            if (left == null && used == null) {
                return null;
            }
            return new Reading(body, left, used, limit, text(data, "plan"),
                    longOf(today.path("requests")), longOf(today.path("resets_at")),
                    longOf(data.path("requests_per_minute_key")), longOf(data.path("concurrency")), null);
        } catch (RuntimeException | IOException e) {
            return null;
        }
    }

    /**
     * 读本 Key 用量端点：{@code GET {base}/api/v1/key}（limits 不可用时的兜底）。
     *
     * @param query 请求
     * @param base  API 根地址
     * @return 读数；端点失败或响应结构不符时返回 null
     */
    private Reading readKey(CreditQuery query, String base) {
        try {
            String url = CreditHttp.join(base, KEY_PATH);
            String body = CreditHttp.fetch(request(query, url), url);
            JsonNode data = MAPPER.readTree(body).path("data");
            JsonNode usage = data.path("usage_today");
            JsonNode limits = data.path("limits");
            BigDecimal limit = decimal(limits.path("usd_per_day"));
            BigDecimal used = decimal(usage.path("used_usd"));
            if (used == null) {
                used = decimal(usage.path("cost_usd"));
            }
            if (used == null && limit == null) {
                return null;
            }
            BigDecimal left = limit == null || used == null ? null : limit.subtract(used);
            String plan = Boolean.TRUE.equals(boolOf(data.path("is_free_tier"))) ? "free" : text(data, "plan");
            return new Reading(body, left, used, limit, plan,
                    longOf(usage.path("requests")), longOf(usage.path("resets_at")),
                    longOf(limits.path("requests_per_minute_key")), longOf(limits.path("concurrency")), null);
        } catch (RuntimeException | IOException e) {
            return null;
        }
    }

    /**
     * 读付费余额端点：{@code GET {base}/api/v1/credits}。
     *
     * <p>该端点并非所有部署都有（早期免费档返回 404 not_found），查不到时按
     * 「无付费余额」处理，不影响额度读数。</p>
     *
     * @param query 请求
     * @param base  API 根地址
     * @return 读数；端点失败或响应结构不符时返回 null
     */
    private Reading readCredits(CreditQuery query, String base) {
        try {
            String url = CreditHttp.join(base, CREDITS_PATH);
            String body = CreditHttp.fetch(request(query, url), url);
            JsonNode root = MAPPER.readTree(body);
            JsonNode data = root.hasNonNull("available_usd") ? root : root.path("data");
            BigDecimal available = decimal(data.path("available_usd"));
            if (available == null) {
                return null;
            }
            return new Reading(body, null, null, null, text(data, "plan"), null, null, null, null, available);
        } catch (RuntimeException | IOException e) {
            return null;
        }
    }

    /**
     * 一次读数：原始响应 + 额度字段。
     *
     * @param raw         原始响应
     * @param left        当日剩余额度
     * @param used        今日已用
     * @param limit       每日额度上限
     * @param plan        套餐名
     * @param requests    今日请求数
     * @param resetsAt    额度重置时刻（epoch 毫秒）
     * @param rpm         每分钟请求上限
     * @param concurrency 并发上限
     * @param available   付费余额（只有 credits 端点给）
     */
    private record Reading(String raw, BigDecimal left, BigDecimal used, BigDecimal limit, String plan,
                           Long requests, Long resetsAt, Long rpm, Long concurrency, BigDecimal available) {
    }

    /**
     * 推断 Coarena API 根地址：供应商行的上游地址可能是
     * {@code https://coarena.ai/api/v1} 或根地址，都归一到根。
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
        if (text.endsWith("/api/v1")) {
            text = text.substring(0, text.length() - "/api/v1".length());
        } else if (text.endsWith("/v1")) {
            text = text.substring(0, text.length() - 3);
        }
        return text.isBlank() ? DEFAULT_BASE : text;
    }

    /**
     * 组装请求：GET + Bearer 令牌（CreditHttp 按 Authorization 头默认补 Bearer），
     * 自定义请求头原样带过去。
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
     * 组装一段读数（美元）。
     *
     * @param label  段名
     * @param amount 金额
     * @return 读数
     */
    private static BalancePart part(String label, BigDecimal amount) {
        BalancePart part = new BalancePart();
        part.setLabel(label);
        part.setAmount(amount);
        part.setCurrency(CURRENCY);
        return part;
    }

    /**
     * 金额节点 → BigDecimal（数字或字符串）。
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
