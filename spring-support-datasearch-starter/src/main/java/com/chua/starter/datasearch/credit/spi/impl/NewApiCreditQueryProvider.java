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
 * new-api / one-api 系中转站的余额实现。
 *
 * <p>这类站点统一暴露 {@code GET /api/usage/token/}，返回
 * {@code data.total_granted / data.total_used / data.total_available}（令牌层额度），
 * 单位是站点额度（默认 {@code 500000} 额度 = 1 美元）。</p>
 *
 * <p><b>两处实测坑（2026-12-09 真实 Key 复验）：</b></p>
 * <ul>
 *   <li><b>路径要带尾斜杠</b>：{@code /api/usage/token}（无尾斜杠）回 <b>301</b> 跳到
 *       {@code /api/usage/token/}；{@code CreditHttp} 不跟随重定向，直接按 301 判失败。
 *       这里固定用带尾斜杠的路径。</li>
 *   <li><b>令牌层额度不等于账户余额</b>：令牌开了「无限额度」时
 *       {@code data.total_available} 恒为 0，而真实余额在
 *       {@code data.user_quota.total_available}（同一响应里的账户层）。
 *       只读令牌层会把有余额的站点显示成 0 元。因此这里<b>优先读账户层</b>，
 *       账户层没有再回落令牌层。</li>
 * </ul>
 *
 * <p>换算比例取站点的 {@code /api/status} → {@code data.quota_per_unit}（默认
 * 500000）；读不到时用默认比例。令牌走 {@code Authorization: Bearer sk-xxx}，
 * 地址只给站点根地址即可，末尾的 {@code /v1}、{@code /api} 会被去掉再拼接口路径。</p>
 *
 * @author CH
 * @since 4.0.0.54
 */
@Spi("new-api")
public class NewApiCreditQueryProvider implements CreditQueryProvider {

    /**
     * 站点根地址里需要剥掉的后缀
     */
    private static final String[] BASE_SUFFIX = {"/api/usage", "/api", "/v1"};

    /**
     * 余额接口路径（<b>必须带尾斜杠</b>：无尾斜杠回 301，而 301 不跟随重定向）
     */
    private static final String USAGE_PATH = "/api/usage/token/";

    /**
     * 站点信息接口路径（取 {@code quota_per_unit} 换算比例）
     */
    private static final String STATUS_PATH = "/api/status";

    /**
     * 额度换算：500000 额度 = 1 美元（站点 {@code quota_per_unit} 的缺省值）
     */
    private static final BigDecimal DEFAULT_QUOTA_PER_UNIT = BigDecimal.valueOf(500_000L);

    /**
     * 响应映射器
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String name() {
        return "new-api";
    }

    /**
     * 按 new-api 口径查询余额。
     *
     * <p>读数优先取<b>账户层</b>（{@code data.user_quota}）的剩余与已用——这才是用户
     * 账户里真实的余额；令牌层（{@code data.total_available}）在「无限额度」令牌下恒为 0，
     * 只有账户层缺失时才回落。页面按 剩余 ÷ (剩余 + 已用) 画额度进度条。</p>
     *
     * @param query 请求
     * @return 结果；查不到时 error 有值
     */
    @Override
    public CreditResult query(CreditQuery query) {
        try {
            String url = CreditHttp.join(base(query.getUrl()), USAGE_PATH);
            String raw = CreditHttp.fetch(query, url);
            JsonNode root = MAPPER.readTree(raw);
            JsonNode data = root.path("data");
            BigDecimal perUnit = quotaPerUnit(query);
            Map<String, Object> extra = new LinkedHashMap<>(8);

            JsonNode userQuota = data.path("user_quota");
            // 令牌层：令牌自身的额度（不是 0 时代表本 Key 有独立上限）
            BigDecimal tokenRemain = money(data.path("total_available"), perUnit);
            BigDecimal tokenUsed = money(data.path("total_used"), perUnit);
            // 账户层：账号真实余额
            BigDecimal userRemain = money(userQuota.path("total_available"), perUnit);
            BigDecimal userUsed = money(userQuota.path("total_used"), perUnit);
            boolean unlimited = Boolean.TRUE.equals(boolOf(data.path("unlimited_quota")));

            BigDecimal remain;
            BigDecimal used;
            String scope;
            if (!unlimited && tokenRemain != null) {
                // 令牌有自己的上限：本 Key 的真实可用就是令牌剩余
                remain = tokenRemain;
                used = tokenUsed;
                scope = "token";
            } else if (userRemain != null || userUsed != null) {
                // 无限额度令牌：上限来自账号余额
                remain = userRemain;
                used = userUsed;
                scope = "user";
            } else if (tokenRemain != null) {
                remain = tokenRemain;
                used = tokenUsed;
                scope = "token";
            } else {
                return CreditResult.fail(name(),
                        "余额响应里没有 user_quota / total_available 字段（接口结构可能已变更）");
            }
            BigDecimal granted = money(data.path("total_granted"), perUnit);
            if (granted != null) {
                extra.put("total_granted_usd", granted);
            }
            if (unlimited) {
                extra.put("unlimited_quota", Boolean.TRUE);
            }
            extra.put("quota_per_unit", perUnit);
            extra.put("scope", scope);
            if (tokenRemain != null) {
                extra.put("token_remain_usd", tokenRemain);
            }
            if (userRemain != null) {
                extra.put("user_remain_usd", userRemain);
            }
            if (data.hasNonNull("name")) {
                extra.put("token_name", data.path("name").asText());
            }
            if (data.hasNonNull("expires_at")) {
                long expiresAt = data.path("expires_at").asLong();
                // 0 表示永不过期，别让面板把「0」当成一个到期时刻展示
                if (expiresAt > 0) {
                    extra.put("expires_at", expiresAt);
                }
            }
            // parts[0] 必须是「剩余」语义：页面按 剩余÷(剩余+已用) 画额度进度条。
            // 上游只给了「已用」而没有「剩余」时，不能把已用当余额摆进度条，
            // 改走 okData（parts 为空）+ extra 的用量口径
            if (remain == null) {
                extra.put("used_usd", used);
                CreditResult result = CreditResult.okData(name(), raw);
                result.setExtra(extra);
                return result;
            }
            List<BalancePart> balanceParts = new ArrayList<>(2);
            balanceParts.add(part("剩余额度", remain));
            if (used != null) {
                balanceParts.add(part("已用额度", used));
            }
            CreditResult result = CreditResult.ok(name(), balanceParts, raw);
            result.setExtra(extra);
            return result;
        } catch (RuntimeException | IOException e) {
            return CreditResult.fail(name(), e.getMessage());
        }
    }

    /**
     * 站点额度换算比例：取 {@code /api/status} 的 {@code data.quota_per_unit}，
     * 读不到时用默认 500000。
     *
     * @param query 请求
     * @return 每美元对应的额度数
     */
    private BigDecimal quotaPerUnit(CreditQuery query) {
        try {
            String base = base(query.getUrl());
            if (base == null) {
                return DEFAULT_QUOTA_PER_UNIT;
            }
            String url = CreditHttp.join(base, STATUS_PATH);
            CreditQuery request = new CreditQuery();
            request.setKind(query.getKind());
            request.setUrl(url);
            request.setOriginUrl(query.getOriginUrl());
            request.setMethod("GET");
            request.setProxy(query.getProxy());
            if (query.getHeaders() != null) {
                for (Map.Entry<String, String> entry : query.getHeaders().entrySet()) {
                    request.header(entry.getKey(), entry.getValue());
                }
            }
            String raw = CreditHttp.fetch(request, url);
            JsonNode value = MAPPER.readTree(raw).path("data").path("quota_per_unit");
            if (value.isNumber()) {
                BigDecimal perUnit = value.decimalValue();
                if (perUnit.signum() > 0) {
                    return perUnit;
                }
            }
        } catch (RuntimeException | IOException e) {
            // 比例读不到不是致命错：退回默认比例，余额仍按默认口径算
        }
        return DEFAULT_QUOTA_PER_UNIT;
    }

    /**
     * 额度节点 → 美元：按站点 {@code quota_per_unit} 换算。
     *
     * @param node    额度节点
     * @param perUnit 每美元额度数
     * @return 美元值；节点缺失或非法为 null
     */
    private static BigDecimal money(JsonNode node, BigDecimal perUnit) {
        if (node == null || node.isNull() || !node.isValueNode()) {
            return null;
        }
        BigDecimal raw;
        try {
            raw = new BigDecimal(node.asText().trim());
        } catch (NumberFormatException e) {
            return null;
        }
        if (perUnit == null || perUnit.signum() <= 0) {
            return plain(raw);
        }
        return plain(raw.divide(perUnit, 6, java.math.RoundingMode.HALF_UP));
    }

    /**
     * 转普通十进制：{@code stripTrailingZeros} 会把 {@code 20} 变成 {@code 2E+1}，
     * 展示层需要普通十进制串，这里再重建一次。
     *
     * @param value 金额
     * @return 普通十进制
     */
    private static BigDecimal plain(BigDecimal value) {
        return new BigDecimal(value.stripTrailingZeros().toPlainString());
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
        part.setCurrency("USD");
        return part;
    }

    /**
     * 剥掉站点根地址上多余的后缀。
     *
     * @param url 原始地址
     * @return 站点根地址
     */
    private static String base(String url) {
        if (url == null) {
            return null;
        }
        String text = url.trim();
        for (String suffix : BASE_SUFFIX) {
            if (text.endsWith(suffix)) {
                text = text.substring(0, text.length() - suffix.length());
                break;
            }
        }
        return text;
    }
}
