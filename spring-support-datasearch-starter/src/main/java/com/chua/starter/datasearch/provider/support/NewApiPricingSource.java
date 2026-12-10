package com.chua.starter.datasearch.provider.support;

import com.chua.starter.datasearch.provider.model.ProviderPricingRefresh;
import com.chua.starter.datasearch.provider.model.ProviderPricingRule;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * new-api / one-api 系中转站的价格表实时读取。
 *
 * <p>这类站点的公开价目表在 {@code GET /api/pricing}（无需 Key），配套的换算比例在
 * {@code GET /api/status} 的 {@code data.quota_per_unit}（默认 500000 额度 = 1 美元）。
 * 价格不是直接给美元，而是给<b>倍率</b>，需要按站点的额度公式换算：</p>
 *
 * <pre>
 * 消耗额度 = (prompt + completion × completion_ratio) × model_ratio × group_ratio
 * 1 美元   = quota_per_unit 额度
 * 每百万输入 token = model_ratio × group_ratio × 1_000_000 / quota_per_unit
 * 每百万输出 token = model_ratio × completion_ratio × group_ratio × 1_000_000 / quota_per_unit
 * </pre>
 *
 * <p>{@code quota_type=1}（按次计费）的模型价格在 {@code model_price}，单位是每次的美元价；
 * 这类模型产出 {@code unit=request} 的规则。</p>
 *
 * <p><b>数据可信度</b>：中转站的价目表是站主自己填的，可能整表未配置——实测某站
 * 15 个按量模型共用同一倍率（折算全部 $75/M，连「免费」模型也是），164 个按次模型
 * 全为 0。这种「所有模型一个倍率」的形态明显是默认占位值，照搬会写入不真实的价格。
 * 因此 {@link #parse} 会检测该形态并直接返回失败原因，宁可不写也不写假价。</p>
 *
 * @author CH
 * @since 4.0.0.63
 */
public final class NewApiPricingSource {

    /**
     * 价目表端点
     */
    private static final String PRICING_PATH = "/api/pricing";

    /**
     * 站点信息端点（取 quota_per_unit）
     */
    private static final String STATUS_PATH = "/api/status";

    /**
     * 额度换算缺省值：500000 额度 = 1 美元
     */
    private static final BigDecimal DEFAULT_QUOTA_PER_UNIT = BigDecimal.valueOf(500_000L);

    /**
     * 每百万 token
     */
    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000L);

    /**
     * 「疑似占位价」判定：按量模型数达到该值且只有一个倍率时才判
     */
    private static final int PLACEHOLDER_MIN_MODELS = 3;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 工具类私有构造器，禁止实例化。
     */
    private NewApiPricingSource() {
    }

    /**
     * 抓取 site 的 status + pricing 并解析。
     *
     * @param baseUrl 站点根地址（可带 /v1、/api，会剥掉）
     * @return 刷新结果；失败时 error 有值、rules 为空
     */
    public static ProviderPricingRefresh fetch(String baseUrl) {
        String base = base(baseUrl);
        if (base == null || base.isBlank()) {
            return ProviderPricingRefresh.unsupported();
        }
        try {
            String statusJson = get(base + STATUS_PATH);
            String pricingJson = get(base + PRICING_PATH);
            String fetchedAt = Instant.now().toString();
            return parse(pricingJson, statusJson, base + PRICING_PATH, fetchedAt);
        } catch (IOException | InterruptedException | IllegalArgumentException e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return ProviderPricingRefresh.fail("站点价目表抓取失败: " + e.getMessage());
        }
    }

    /**
     * 解析价目表（独立出来便于用固定样本回归，不依赖网络）。
     *
     * @param pricingJson 价目表响应
     * @param statusJson  站点信息响应（可为空，缺省按 500000 换算）
     * @param sourceUrl   来源地址
     * @param fetchedAt   抓取时间
     * @return 刷新结果
     */
    public static ProviderPricingRefresh parse(String pricingJson, String statusJson,
                                               String sourceUrl, String fetchedAt) {
        if (pricingJson == null || pricingJson.isBlank()) {
            return ProviderPricingRefresh.fail("站点价目表内容为空");
        }
        final JsonNode root;
        try {
            root = MAPPER.readTree(pricingJson);
        } catch (Exception e) {
            return ProviderPricingRefresh.fail("站点价目表不是合法 JSON: " + e.getMessage());
        }
        JsonNode data = root.path("data");
        if (!data.isArray() || data.isEmpty()) {
            return ProviderPricingRefresh.fail("站点价目表没有 data 数组（接口结构可能已变更）");
        }
        BigDecimal perUnit = quotaPerUnit(statusJson);
        JsonNode groupRatioNode = root.path("group_ratio");

        List<ProviderPricingRule> rules = new ArrayList<>(data.size() * 2);
        Set<String> ratios = new LinkedHashSet<>();
        int metered = 0;
        for (JsonNode item : data) {
            String model = item.path("model_name").asText("").trim();
            if (model.isEmpty()) {
                continue;
            }
            int quotaType = item.path("quota_type").asInt(0);
            if (quotaType == 1) {
                BigDecimal fixed = decimal(item.path("model_price"));
                if (fixed != null && fixed.signum() > 0) {
                    rules.add(rule(model, "request", "request", BigDecimal.ONE, fixed,
                            "站点价目表：按次计费 model_price=" + fixed.toPlainString() + " USD/次",
                            sourceUrl, fetchedAt));
                }
                continue;
            }
            BigDecimal ratio = decimal(item.path("model_ratio"));
            if (ratio == null || ratio.signum() <= 0) {
                continue;
            }
            metered++;
            ratios.add(ratio.stripTrailingZeros().toPlainString());
            BigDecimal group = groupRatio(groupRatioNode, item.path("enable_groups"));
            BigDecimal input = ratio.multiply(group).multiply(MILLION)
                    .divide(perUnit, 6, RoundingMode.HALF_UP);
            BigDecimal completion = decimal(item.path("completion_ratio"));
            String note = "站点价目表：model_ratio=" + ratio.stripTrailingZeros().toPlainString()
                    + " completion_ratio=" + (completion == null ? "0" : completion.stripTrailingZeros().toPlainString())
                    + " group_ratio=" + group.stripTrailingZeros().toPlainString()
                    + " quota_per_unit=" + perUnit.stripTrailingZeros().toPlainString();
            rules.add(rule(model, "input_cache_miss", "token", MILLION, input, note, sourceUrl, fetchedAt));
            if (completion != null && completion.signum() > 0) {
                BigDecimal output = ratio.multiply(completion).multiply(group).multiply(MILLION)
                        .divide(perUnit, 6, RoundingMode.HALF_UP);
                rules.add(rule(model, "output", "token", MILLION, output, note, sourceUrl, fetchedAt));
            }
        }
        if (rules.isEmpty()) {
            return ProviderPricingRefresh.fail("站点价目表没有可用的按量价格（可能整表未配置）");
        }
        // 占位价识别：只有 1 个倍率且按量模型 ≥3 家，说明站主没有逐模型配置价格
        if (metered >= PLACEHOLDER_MIN_MODELS && ratios.size() == 1) {
            String only = ratios.iterator().next();
            BigDecimal input = new BigDecimal(only).multiply(MILLION)
                    .divide(perUnit, 6, RoundingMode.HALF_UP);
            return ProviderPricingRefresh.fail("站点价目表疑似未配置："
                    + metered + " 个按量模型共用同一倍率 " + only
                    + "（折算 $" + input.stripTrailingZeros().toPlainString() + "/百万 token），"
                    + "不予写入，避免把占位值当成真实报价");
        }
        return ProviderPricingRefresh.ok(rules, fetchedAt);
    }

    /**
     * 站点额度换算比例：{@code data.quota_per_unit}，缺失或非法时用默认值。
     *
     * @param statusJson 站点信息响应
     * @return 每美元额度数
     */
    private static BigDecimal quotaPerUnit(String statusJson) {
        if (statusJson == null || statusJson.isBlank()) {
            return DEFAULT_QUOTA_PER_UNIT;
        }
        try {
            BigDecimal value = decimal(MAPPER.readTree(statusJson).path("data").path("quota_per_unit"));
            if (value != null && value.signum() > 0) {
                return value;
            }
        } catch (Exception ignored) {
            // 比例读不到不是致命错：退回默认比例
        }
        return DEFAULT_QUOTA_PER_UNIT;
    }

    /**
     * 取模型所属分组的倍率：按 {@code enable_groups} 的第一个分组查 {@code group_ratio}，
     * 查不到按 1 处理。
     *
     * @param groupRatioNode 价目表的 group_ratio 节点
     * @param enableGroups   模型可用分组
     * @return 分组倍率
     */
    private static BigDecimal groupRatio(JsonNode groupRatioNode, JsonNode enableGroups) {
        if (groupRatioNode == null || !groupRatioNode.isObject() || enableGroups == null
                || !enableGroups.isArray() || enableGroups.isEmpty()) {
            return BigDecimal.ONE;
        }
        for (JsonNode group : enableGroups) {
            BigDecimal value = decimal(groupRatioNode.path(group.asText("")));
            if (value != null && value.signum() > 0) {
                return value;
            }
        }
        return BigDecimal.ONE;
    }

    /**
     * 构建一条规则。
     *
     * @param model    模型名
     * @param item     计费项
     * @param unit     单位
     * @param quantity 每 N 个单位
     * @param price    USD 单价
     * @param note     备注
     * @param sourceUrl 来源地址
     * @param fetchedAt 抓取时间
     * @return 规则
     */
    private static ProviderPricingRule rule(String model, String item, String unit, BigDecimal quantity,
                                            BigDecimal price, String note, String sourceUrl, String fetchedAt) {
        ProviderPricingRule rule = new ProviderPricingRule();
        rule.setModelPattern(model);
        rule.setItem(item);
        rule.setUnit(unit);
        rule.setQuantity(quantity);
        rule.setStandardPrice(price);
        rule.setCurrency("USD");
        rule.setNote(note);
        rule.setSourceUrl(sourceUrl);
        rule.setVerified(false);
        rule.setFetchedAt(fetchedAt);
        return rule;
    }

    /**
     * 数字节点 → BigDecimal（数字或字符串）。
     *
     * @param node 节点
     * @return 数值；缺失或非法为 null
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
     * 剥掉站点地址上的接口后缀。
     *
     * @param url 原始地址
     * @return 站点根地址；为空时返回 null
     */
    private static String base(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        String text = url.trim();
        while (text.endsWith("/")) {
            text = text.substring(0, text.length() - 1);
        }
        for (String suffix : new String[]{"/api/pricing", "/api/status", "/api", "/v1"}) {
            if (text.toLowerCase(Locale.ROOT).endsWith(suffix)) {
                text = text.substring(0, text.length() - suffix.length());
                break;
            }
        }
        return text;
    }

    /**
     * 发一次只读 GET。
     *
     * @param url 地址
     * @return 响应体
     * @throws IOException 网络或非 2xx
     */
    private static String get(String url) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "Mozilla/5.0 (compatible; SCNet-provider-pricing/1.0)")
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + " @ " + url);
        }
        return response.body();
    }
}
