package com.chua.starter.datasearch.credit.spi.impl;

import com.chua.common.support.spi.annotations.Spi;
import com.chua.starter.datasearch.credit.model.BalancePart;
import com.chua.starter.datasearch.credit.model.CreditQuery;
import com.chua.starter.datasearch.credit.model.CreditResult;
import com.chua.starter.datasearch.credit.spi.CreditQueryProvider;
import com.chua.starter.datasearch.credit.support.CreditExpressions;
import com.chua.starter.datasearch.credit.support.CreditHttp;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * sub2api 系中转站的余额实现。
 *
 * <p>默认走 sub2api 给 API Key 的用量口径 {@code GET {base}/v1/usage}，鉴权为
 * {@code Authorization: Bearer <sk-Key>}。响应顶层可能同时带钱包余额 {@code balance}、
 * 单 Key 额度 {@code quota}（limit / used / remaining）、订阅窗口 {@code subscription}
 * （日 / 周 / 月额度与已用）和速率窗口 {@code rate_limits}；按订阅 → 额度 → 钱包余额 →
 * 速率窗口的顺序取一组主读数，其余写进 {@code extra}。</p>
 *
 * <p>兼容旧部署：{@code /v1/usage} 不可用（404 / 非 JSON / 认证拒绝）时回落
 * {@code GET {base}/api/v1/subscriptions}；该接口只认登录会话 JWT，不再作为默认入口。
 * 旧接口响应为 {@code {code, message, data:[订阅]}}，每个订阅内嵌分组 {@code group}
 * 的日 / 周 / 月额度上限，订阅自身带对应已用（均为 USD）：余额按「月额度 − 月已用」
 * 计算，月额度缺省时降级周、日；分组未配额度（按量计费订阅）时算不出「剩余」，
 * 按成功返回逐订阅明细（只带已用），不把已用当余额。</p>
 *
 * <p>逐订阅明细（分组 / 状态 / 起订 / 到期 / 窗口上限与用量）放进结果的 {@code extra}
 * 附加数据（{@code mode=subscription}），前端余额面板据此渲染 sub2api 专属的订阅视图。</p>
 *
 * @author CH
 * @since 4.0.0.54
 */
@Spi("sub2api")
public class Sub2ApiCreditQueryProvider implements CreditQueryProvider {

    /**
     * API Key 用量接口路径（默认口径）
     */
    private static final String USAGE_PATH = "/v1/usage";

    /**
     * 旧部署兼容：部分站点只暴露不带版本前缀的 /usage
     */
    private static final String LEGACY_USAGE_PATH = "/usage";

    /**
     * 订阅余额接口路径（登录会话 JWT 口径，旧入口兼容）
     */
    private static final String SUBSCRIPTIONS_PATH = "/api/v1/subscriptions";

    /**
     * 站点根地址可能带的接口前缀（长前缀优先）
     */
    private static final String[] API_PREFIXES = {"/api/v1", "/v1", "/api"};

    /**
     * 额度币种（sub2api 的额度 / 用量字段均以美元计）
     */
    private static final String CURRENCY = "USD";

    /**
     * 读数小数位
     */
    private static final int SCALE_DIGITS = 6;

    /**
     * 响应 映射器
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    public String name() {
        return "sub2api";
    }

    /**
     * 按 sub2api 口径查询余额：默认 API Key 的 /v1/usage，旧部署回落会话订阅接口。
     *
     * <p>页面显式配了表达式时以表达式为准，对最终响应取数；否则先按 {@code /v1/usage}
     * 的 wallet / quota / subscription / rate_limits 结构解析，再回落
     * {@code /api/v1/subscriptions}。</p>
     *
     * @param query 请求
     * @return 结果；查不到时 error 有值
     */
    @Override
    public CreditResult query(CreditQuery query) {
        String base = stripApiPrefixes(query.getUrl());
        if (base == null) {
            return CreditResult.fail(name(), "未配置供应商上游地址");
        }
        String usageError = null;
        for (String path : new String[]{USAGE_PATH, LEGACY_USAGE_PATH}) {
            try {
                String raw = CreditHttp.fetch(query, CreditHttp.join(base, path));
                if (query.getExpression() != null && !query.getExpression().isBlank()) {
                    return CreditExpressions.parse(query.getExpression(), raw, name(), query.getBilling());
                }
                CreditResult usage = parseUsage(raw);
                if (usage != null) {
                    return usage;
                }
                usageError = "用量接口响应未包含余额 / 额度字段";
            } catch (RuntimeException e) {
                usageError = e.getMessage();
            }
        }
        try {
            String raw = CreditHttp.fetch(query, CreditHttp.join(base, SUBSCRIPTIONS_PATH));
            if (query.getExpression() != null && !query.getExpression().isBlank()) {
                return CreditExpressions.parse(query.getExpression(), raw, name(), query.getBilling());
            }
            CreditResult subscriptions = parseSubscriptions(raw);
            if (subscriptions.isOk()) {
                return subscriptions;
            }
            // 两种口径都失败时把两边的真实原因一起给出，页面能判断该换 Key 还是换口径
            String subError = subscriptions.getError();
            return CreditResult.fail(name(), usageError == null
                    ? subError
                    : "API Key 用量接口: " + usageError + "；会话订阅接口: " + subError);
        } catch (RuntimeException e) {
            return CreditResult.fail(name(), usageError == null
                    ? e.getMessage()
                    : "API Key 用量接口: " + usageError + "；会话订阅接口: " + e.getMessage());
        }
    }

    /**
     * 解析 API Key 用量响应（{@code /v1/usage}）。
     *
     * <p>按「订阅 → 单 Key 额度 → 钱包余额 → 速率窗口」的顺序取一组主读数：
     * 订阅窗口优先展示可算剩余的一组；{@code quota} 给出 limit / used / remaining；
     * 钱包只有余额时按单段返回；只有速率窗口时取第一组可算剩余的窗口。其它结构化
     * 字段（额度、速率窗口、套餐、到期）放进 {@code extra}，供前端扩展展示。</p>
     *
     * @param raw 原始响应
     * @return 结果；响应不是可识别的用量结构时为 null（调用方继续回落旧接口）
     */
    private CreditResult parseUsage(String raw) {
        JsonNode root;
        try {
            root = MAPPER.readTree(raw);
        } catch (Exception e) {
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        if (root.has("isValid") && !root.path("isValid").asBoolean(true)) {
            String message = text(root, "message");
            return CreditResult.fail(name(), "API Key 不可用"
                    + (message == null ? "（isValid=false）" : "：" + message));
        }
        String unit = text(root, "unit");
        if (unit == null || unit.isBlank()) {
            unit = CURRENCY;
        }
        JsonNode subscription = root.get("subscription");
        Window subscriptionWindow = subscriptionWindow(subscription);
        if (subscriptionWindow != null) {
            CreditResult result = CreditResult.ok(name(), windowParts(subscriptionWindow, unit), raw);
            result.setCurrency(unit);
            result.setExtra(subscriptionExtra(List.of(usageSubscriptionRow(root, subscription, subscriptionWindow)),
                    subscriptionWindow.key(), false));
            return result;
        }
        // 订阅存在但没有额度上限（按量计费分组）：只展示订阅明细，不把已用当余额
        if (hasSubscriptionData(subscription)) {
            CreditResult result = CreditResult.okData(name(), raw);
            result.setCurrency(unit);
            result.setExtra(subscriptionExtra(List.of(usageSubscriptionRow(root, subscription, null)), "", false));
            return result;
        }
        CreditResult quota = usageQuota(root, unit, raw);
        if (quota != null) {
            return quota;
        }
        BigDecimal balance = decimal(root.get("balance"));
        BigDecimal remaining = decimal(root.get("remaining"));
        BigDecimal wallet = balance != null ? balance : remaining;
        if (wallet != null) {
            CreditResult result = CreditResult.ok(name(), List.of(part("钱包余额", wallet, unit)), raw);
            result.setCurrency(unit);
            Map<String, Object> extra = usageBaseExtra(root, unit);
            extra.put("mode", "wallet");
            extra.put("balance", wallet);
            if (remaining != null) {
                extra.put("remaining", remaining);
            }
            result.setExtra(extra);
            return result;
        }
        CreditResult rateLimits = usageRateLimits(root, unit, raw);
        if (rateLimits != null) {
            return rateLimits;
        }
        CreditResult usageOnly = usageOnly(root, unit, raw);
        if (usageOnly != null) {
            return usageOnly;
        }
        return null;
    }

    /**
     * 仅用量模式：上游只给每日 / 累计用量、不给余额或额度时，按 {@code mode=usage} 返回。
     *
     * <p>典型是订阅制站点（如「无限量」分组）：{@code /v1/usage} 只有
     * {@code daily_usage} 与 {@code usage.today/total} 的 cost 与 token 数，
     * 没有 balance / quota / subscription。此时不能把已用当余额，只把用量放进 extra。</p>
     *
     * @param root 用量响应
     * @param unit 币种 / 单位
     * @param raw  原始响应
     * @return 结果；没有用量结构时为 null
     */
    private CreditResult usageOnly(JsonNode root, String unit, String raw) {
        JsonNode usage = root.get("usage");
        JsonNode daily = root.get("daily_usage");
        boolean hasUsage = usage != null && usage.isObject();
        boolean hasDaily = daily != null && daily.isArray() && daily.size() > 0;
        if (!hasUsage && !hasDaily) {
            return null;
        }
        Map<String, Object> extra = usageBaseExtra(root, unit);
        extra.put("mode", "usage");
        JsonNode today = hasUsage ? usage.get("today") : null;
        JsonNode total = hasUsage ? usage.get("total") : null;
        copyNumber(today, extra, "cost", "today_cost");
        copyNumber(today, extra, "total_tokens", "today_tokens");
        copyNumber(today, extra, "requests", "today_requests");
        copyNumber(total, extra, "cost", "total_cost");
        copyNumber(total, extra, "total_tokens", "total_tokens");
        copyNumber(total, extra, "requests", "total_requests");
        if (hasDaily) {
            extra.put("daily_rows", daily.size());
            String date = text(daily.get(daily.size() - 1), "date");
            if (date != null && !date.isBlank()) {
                extra.put("latest_date", date);
            }
        }
        CreditResult result = CreditResult.okData(name(), raw);
        result.setCurrency(unit);
        result.setExtra(extra);
        return result;
    }

    /**
     * 把上游数字字段复制到 extra（节点缺失或非数字时跳过）。
     *
     * @param source 上游节点
     * @param extra  目标集合
     * @param key    上游字段名
     * @param target 目标字段名
     */
    private static void copyNumber(JsonNode source, Map<String, Object> extra, String key, String target) {
        if (source == null) {
            return;
        }
        JsonNode node = source.get(key);
        if (node != null && node.isNumber()) {
            extra.put(target, node.decimalValue());
        }
    }

    /**
     * 单 Key 额度模式：{@code quota.limit} / {@code quota.used} / {@code quota.remaining}。
     *
     * @param root 用量响应
     * @param unit 币种 / 单位
     * @param raw  原始响应
     * @return 结果；没有可算的剩余时为 null
     */
    private CreditResult usageQuota(JsonNode root, String unit, String raw) {
        JsonNode quota = root.get("quota");
        if (quota == null || !quota.isObject()) {
            return null;
        }
        BigDecimal limit = decimal(quota.get("limit"));
        BigDecimal used = decimal(quota.get("used"));
        BigDecimal remaining = decimal(quota.get("remaining"));
        if (remaining == null && limit != null && used != null) {
            remaining = limit.subtract(used);
        }
        if (remaining == null) {
            return null;
        }
        List<BalancePart> parts = new ArrayList<>(2);
        parts.add(part("剩余额度", remaining, unit));
        if (used != null) {
            parts.add(part("已用额度", used, unit));
        }
        CreditResult result = CreditResult.ok(name(), parts, raw);
        result.setCurrency(unit);
        Map<String, Object> extra = usageBaseExtra(root, unit);
        extra.put("mode", "quota");
        extra.put("remaining", remaining);
        if (limit != null) {
            extra.put("limit", limit);
        }
        if (used != null) {
            extra.put("used", used);
        }
        result.setExtra(extra);
        return result;
    }

    /**
     * 速率窗口模式：取第一组同时有上限与剩余的窗口作为主读数，所有窗口写入 extra。
     *
     * @param root 用量响应
     * @param unit 币种 / 单位
     * @param raw  原始响应
     * @return 结果；没有可算窗口时为 null
     */
    private CreditResult usageRateLimits(JsonNode root, String unit, String raw) {
        JsonNode windows = root.get("rate_limits");
        if (windows == null || !windows.isArray()) {
            return null;
        }
        List<Map<String, Object>> rows = new ArrayList<>(windows.size());
        Map<String, Object> primary = null;
        for (JsonNode window : windows) {
            if (window == null || !window.isObject()) {
                continue;
            }
            String key = text(window, "window");
            BigDecimal limit = decimal(window.get("limit"));
            BigDecimal used = decimal(window.get("used"));
            BigDecimal remaining = decimal(window.get("remaining"));
            if (remaining == null && limit != null && used != null) {
                remaining = limit.subtract(used);
            }
            if (key == null || remaining == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>(6);
            row.put("window", key);
            row.put("remaining", remaining);
            if (limit != null) {
                row.put("limit", limit);
            }
            if (used != null) {
                row.put("used", used);
            }
            String resetAt = text(window, "reset_at");
            if (resetAt != null) {
                row.put("reset_at", resetAt);
            }
            rows.add(row);
            if (primary == null) {
                primary = row;
            }
        }
        if (primary == null) {
            return null;
        }
        String windowKey = String.valueOf(primary.get("window"));
        List<BalancePart> parts = new ArrayList<>(2);
        parts.add(part(windowKey + " 剩余", (BigDecimal) primary.get("remaining"), unit));
        Object used = primary.get("used");
        if (used instanceof BigDecimal amount) {
            parts.add(part(windowKey + " 已用", amount, unit));
        }
        CreditResult result = CreditResult.ok(name(), parts, raw);
        result.setCurrency(unit);
        Map<String, Object> extra = usageBaseExtra(root, unit);
        extra.put("mode", "rate_limits");
        extra.put("rate_limits", rows);
        result.setExtra(extra);
        return result;
    }

    /**
     * 组装用量响应里通用的展示字段（套餐 / 状态 / 到期 / 单位）。
     *
     * @param root 用量响应
     * @param unit 币种 / 单位
     * @return 附加数据
     */
    private static Map<String, Object> usageBaseExtra(JsonNode root, String unit) {
        Map<String, Object> extra = new LinkedHashMap<>(8);
        extra.put("unit", unit);
        copyText(root, extra, "status");
        copyText(root, extra, "planName", "plan_name", "plan");
        copyText(root, extra, "expires_at");
        return extra;
    }

    /**
     * 订阅窗口的明细行（沿用旧订阅视图的字段名，前端无需区分两种接口）。
     *
     * @param root         用量响应
     * @param subscription 订阅节点
     * @param window       额度窗口；无上限时为 null
     * @return 行数据
     */
    private static Map<String, Object> usageSubscriptionRow(JsonNode root, JsonNode subscription, Window window) {
        Map<String, Object> row = new LinkedHashMap<>();
        String group = text(subscription, "group");
        if (group == null) {
            group = text(root, "planName");
        }
        if (group == null) {
            JsonNode groupNode = subscription == null ? null : subscription.get("group");
            group = text(groupNode, "name");
        }
        if (group != null) {
            row.put("group", group);
        }
        String status = text(subscription, "status");
        if (status == null) {
            status = text(root, "status");
        }
        if (status != null) {
            row.put("status", status);
        }
        String expiresAt = text(subscription, "expires_at");
        if (expiresAt == null) {
            expiresAt = text(root, "expires_at");
        }
        if (expiresAt != null) {
            row.put("expires_at", expiresAt);
        }
        String startsAt = text(subscription, "starts_at");
        if (startsAt != null) {
            row.put("starts_at", startsAt);
        }
        if (window != null) {
            row.put("window", window.key());
            row.put("limit", window.limit());
            row.put("usage", window.usage());
            row.put("remain", window.limit().subtract(window.usage()));
        } else {
            BigDecimal usage = subscriptionUsage(subscription);
            if (usage != null) {
                row.put("usage", usage);
            }
        }
        return row;
    }

    /**
     * 订阅额度窗口：月 → 周 → 日，取第一个配了上限的窗口。
     *
     * @param subscription 订阅节点
     * @return 窗口；没有上限时为 null
     */
    private static Window subscriptionWindow(JsonNode subscription) {
        if (subscription == null || !subscription.isObject()) {
            return null;
        }
        BigDecimal monthlyLimit = decimal(subscription.get("monthly_limit_usd"));
        if (monthlyLimit != null) {
            return new Window("monthly", monthlyLimit, orZero(decimal(subscription.get("monthly_usage_usd"))));
        }
        BigDecimal weeklyLimit = decimal(subscription.get("weekly_limit_usd"));
        if (weeklyLimit != null) {
            return new Window("weekly", weeklyLimit, orZero(decimal(subscription.get("weekly_usage_usd"))));
        }
        BigDecimal dailyLimit = decimal(subscription.get("daily_limit_usd"));
        if (dailyLimit != null) {
            return new Window("daily", dailyLimit, orZero(decimal(subscription.get("daily_usage_usd"))));
        }
        return null;
    }

    /**
     * 是否有可展示的订阅数据。
     *
     * @param subscription 订阅节点
     * @return 有任一用量 / 上限 / 到期字段时为 true
     */
    private static boolean hasSubscriptionData(JsonNode subscription) {
        return subscription != null && subscription.isObject()
                && (subscriptionUsage(subscription) != null
                || subscription.get("monthly_limit_usd") != null
                || subscription.get("weekly_limit_usd") != null
                || subscription.get("daily_limit_usd") != null
                || text(subscription, "expires_at") != null);
    }

    /**
     * 订阅已用金额：月 → 周 → 日。
     *
     * @param subscription 订阅节点
     * @return 已用；缺失时为 null
     */
    private static BigDecimal subscriptionUsage(JsonNode subscription) {
        if (subscription == null || !subscription.isObject()) {
            return null;
        }
        BigDecimal monthly = decimal(subscription.get("monthly_usage_usd"));
        if (monthly != null) {
            return monthly;
        }
        BigDecimal weekly = decimal(subscription.get("weekly_usage_usd"));
        if (weekly != null) {
            return weekly;
        }
        return decimal(subscription.get("daily_usage_usd"));
    }

    /**
     * 窗口读数：剩余 + 已用（可选）。
     *
     * @param window 窗口
     * @param unit   币种 / 单位
     * @return 读数
     */
    private static List<BalancePart> windowParts(Window window, String unit) {
        List<BalancePart> parts = new ArrayList<>(2);
        parts.add(part("剩余额度", window.limit().subtract(window.usage()), unit));
        parts.add(part("已用额度", window.usage(), unit));
        return parts;
    }

    /**
     * 读字符串字段（缺失 / null 为 null）。
     *
     * @param node 节点
     * @param key  字段
     * @return 文本；缺失时为 null
     */
    private static String text(JsonNode node, String key) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(key);
        return value == null || value.isNull() ? null : value.asText();
    }

    /**
     * 复制第一个存在的文本字段到附加数据。
     *
     * @param source 源节点
     * @param target 目标 Map
     * @param keys   候选键
     */
    private static void copyText(JsonNode source, Map<String, Object> target, String... keys) {
        if (source == null || keys == null || keys.length == 0) {
            return;
        }
        String targetKey = keys[0];
        for (String key : keys) {
            String value = text(source, key);
            if (value != null && !value.isBlank()) {
                target.put(targetKey, value);
                return;
            }
        }
    }

    /**
     * 解析订阅列表：信封错误透传；配了额度的订阅按「月 → 周 → 日」窗口算剩余后
     * 汇总成两段读数，分组未配额度时只回逐订阅明细（{@code mode=subscription}，
     * 余额读数留空）。
     *
     * @param raw 原始响应
     * @return 结果
     */
    private CreditResult parseSubscriptions(String raw) {
        JsonNode root;
        try {
            root = MAPPER.readTree(raw);
        } catch (Exception e) {
            return CreditResult.fail(name(), "响应不是合法 JSON: " + e.getMessage());
        }
        JsonNode code = root.path("code");
        if (code.isNumber() && code.asInt() != 0) {
            String message = root.path("message").asText("");
            return CreditResult.fail(name(), "上游返回错误 code=" + code.asInt()
                    + (message.isBlank() ? "" : "：" + message));
        }
        JsonNode data = root.path("data");
        if (!data.isArray() || data.isEmpty()) {
            return CreditResult.fail(name(), "未返回订阅列表，无法计算余额");
        }
        BigDecimal remain = BigDecimal.ZERO;
        BigDecimal used = BigDecimal.ZERO;
        boolean hasRemain = false;
        boolean hasUsed = false;
        List<Map<String, Object>> subscriptions = new ArrayList<>(data.size());
        String windowKey = null;
        boolean mixedWindow = false;
        for (JsonNode subscription : data) {
            Window window = windowOf(subscription);
            subscriptions.add(subscriptionRow(subscription, window));
            if (window != null) {
                if (windowKey == null) {
                    windowKey = window.key();
                } else if (!windowKey.equals(window.key())) {
                    mixedWindow = true;
                }
                remain = remain.add(window.limit().subtract(window.usage()));
                used = used.add(window.usage());
                hasRemain = true;
                hasUsed = true;
                continue;
            }
            // 分组未配额度：剩余算不出，已用仍可汇总
            BigDecimal usage = firstUsage(subscription);
            if (usage != null) {
                used = used.add(usage);
                hasUsed = true;
            }
        }
        if (!hasRemain) {
            if (!hasUsed) {
                return CreditResult.fail(name(), "订阅未返回额度与用量，无法计算余额");
            }
            // 分组未配额度上限（按量计费订阅，如 Codex 套餐）：没有「剩余额度」可算，
            // 不能把已用当余额返回；按成功回逐订阅明细（只带已用），两段读数留空，
            // 前端按 mode=subscription 渲染订阅视图，也不会再落进 billing 余额探测
            CreditResult result = CreditResult.okData(name(), raw);
            result.setCurrency(CURRENCY);
            result.setExtra(subscriptionExtra(subscriptions, "", false));
            return result;
        }
        List<BalancePart> parts = new ArrayList<>(2);
        parts.add(part("剩余额度", remain));
        if (hasUsed) {
            parts.add(part("已用额度", used));
        }
        CreditResult result = CreditResult.ok(name(), parts, raw);
        // 供应商专属结构化数据：面板据此渲染 sub2api 的「逐订阅」视图
        // （分组 / 状态 / 到期 / 窗口上限与用量），两段读数契约保持不变
        result.setExtra(subscriptionExtra(subscriptions,
                mixedWindow ? "mixed" : (windowKey == null ? "" : windowKey), mixedWindow));
        return result;
    }

    /**
     * 组装订阅制的结构化附加数据：面板据此渲染 sub2api 的「逐订阅」视图
     * （分组 / 状态 / 起订 / 到期 / 窗口上限与用量）。
     *
     * @param subscriptions 逐订阅明细
     * @param window        汇总窗口标识（monthly / weekly / daily / mixed；无窗口为空串）
     * @param mixedWindow   各订阅窗口不一致
     * @return 附加数据
     */
    private static Map<String, Object> subscriptionExtra(List<Map<String, Object>> subscriptions,
                                                         String window, boolean mixedWindow) {
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("mode", "subscription");
        extra.put("currency", CURRENCY);
        extra.put("window", mixedWindow ? "mixed" : window);
        extra.put("subscriptions", subscriptions);
        return extra;
    }

    /**
     * 组装一个订阅的结构化明细（{@code extra.subscriptions} 的一行）。
     *
     * <p>只保留有值的键，避免把缺省字段以 null 带给前端；金额为 USD。</p>
     *
     * @param subscription 订阅节点
     * @param window       命中的额度窗口；分组未配额度时为 null
     * @return 行数据
     */
    private static Map<String, Object> subscriptionRow(JsonNode subscription, Window window) {
        Map<String, Object> row = new LinkedHashMap<>();
        String group = subscription.path("group").path("name").asText("");
        if (!group.isBlank()) {
            row.put("group", group);
        }
        String status = subscription.path("status").asText("");
        if (!status.isBlank()) {
            row.put("status", status);
        }
        String expiresAt = subscription.path("expires_at").asText("");
        if (!expiresAt.isBlank()) {
            row.put("expires_at", expiresAt);
        }
        // 起订时间一并透传：前端余额面板的「到期倒计时环」用它算订阅总周期
        String startsAt = subscription.path("starts_at").asText("");
        if (!startsAt.isBlank()) {
            row.put("starts_at", startsAt);
        }
        if (window != null) {
            row.put("window", window.key());
            row.put("limit", window.limit());
            row.put("usage", window.usage());
            row.put("remain", window.limit().subtract(window.usage()));
            return row;
        }
        BigDecimal usage = firstUsage(subscription);
        if (usage != null) {
            row.put("usage", usage);
        }
        return row;
    }

    /**
     * 取该订阅可算剩余的额度窗口：月 → 周 → 日，取第一个配了上限的。
     *
     * <p>上限在订阅的 {@code group} 里，已用在订阅自身；已用缺失按 0 计。</p>
     *
     * @param subscription 订阅节点
     * @return 额度窗口；分组未配额度时为 null
     */
    private static Window windowOf(JsonNode subscription) {
        JsonNode group = subscription.path("group");
        BigDecimal monthlyLimit = decimal(group.path("monthly_limit_usd"));
        if (monthlyLimit != null) {
            return new Window("monthly", monthlyLimit, orZero(decimal(subscription.path("monthly_usage_usd"))));
        }
        BigDecimal weeklyLimit = decimal(group.path("weekly_limit_usd"));
        if (weeklyLimit != null) {
            return new Window("weekly", weeklyLimit, orZero(decimal(subscription.path("weekly_usage_usd"))));
        }
        BigDecimal dailyLimit = decimal(group.path("daily_limit_usd"));
        if (dailyLimit != null) {
            return new Window("daily", dailyLimit, orZero(decimal(subscription.path("daily_usage_usd"))));
        }
        return null;
    }

    /**
     * 分组未配额度时取该订阅的已用（月 → 周 → 日）。
     *
     * @param subscription 订阅节点
     * @return 已用金额；未返回用量为 null
     */
    private static BigDecimal firstUsage(JsonNode subscription) {
        BigDecimal monthly = decimal(subscription.path("monthly_usage_usd"));
        if (monthly != null) {
            return monthly;
        }
        BigDecimal weekly = decimal(subscription.path("weekly_usage_usd"));
        if (weekly != null) {
            return weekly;
        }
        return decimal(subscription.path("daily_usage_usd"));
    }

    /**
     * 组装一段读数（指定币种 / 单位）。
     *
     * @param label  段名
     * @param amount 金额
     * @param unit   币种 / 单位（USD / CNY / %）
     * @return 读数
     */
    private static BalancePart part(String label, BigDecimal amount, String unit) {
        BalancePart part = new BalancePart();
        part.setLabel(label);
        part.setAmount(amount.setScale(SCALE_DIGITS, RoundingMode.HALF_UP).stripTrailingZeros());
        part.setCurrency(unit);
        return part;
    }

    /**
     * 组装一段读数。
     *
     * @param label  段名
     * @param amount 金额
     * @return 读数
     */
    private static BalancePart part(String label, BigDecimal amount) {
        BalancePart part = new BalancePart();
        part.setLabel(label);
        part.setAmount(amount.setScale(SCALE_DIGITS, RoundingMode.HALF_UP).stripTrailingZeros());
        part.setCurrency(CURRENCY);
        return part;
    }

    /**
     * 取节点数值；文本按数字解析（去掉千分位）。
     *
     * @param node 节点
     * @return 数值；缺失或无法解析时为 null
     */
    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        if (!node.isTextual()) {
            return null;
        }
        String text = node.asText().trim().replace(",", "");
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 空值当 0。
     *
     * @param value 数值
     * @return 原值；null 时为 0
     */
    private static BigDecimal orZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /**
     * 剥掉地址尾部的接口前缀，得到站点根地址。
     *
     * <p>供应商行里的上游地址可能是 {@code https://site}、{@code https://site/api}、
     * {@code https://site/v1} 或 {@code https://site/api/v1}，都能推出站点根。</p>
     *
     * @param url 原始地址
     * @return 站点根地址；地址缺失时为 null
     */
    private static String stripApiPrefixes(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String text = url.trim();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        for (String suffix : API_PREFIXES) {
            if (text.endsWith(suffix)) {
                text = text.substring(0, text.length() - suffix.length());
                break;
            }
        }
        return text.isBlank() ? null : text;
    }

    /**
     * 一个额度窗口：窗口标识与上限 / 已用（USD）。
     *
     * @param key   窗口标识（monthly / weekly / daily）
     * @param limit 额度上限
     * @param usage 已用
     */
    private record Window(String key, BigDecimal limit, BigDecimal usage) {
    }
}
