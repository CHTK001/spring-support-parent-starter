package com.chua.starter.datasearch.provider.support;

import com.chua.starter.datasearch.provider.model.ProviderModelInfo;
import com.chua.starter.datasearch.provider.model.ProviderPricingRefresh;
import com.chua.starter.datasearch.provider.model.ProviderPricingRule;
import com.chua.starter.datasearch.provider.spi.ProviderPricingProvider;
import com.chua.starter.datasearch.support.SpiProviders;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.chua.common.support.utils.CollectionUtils;

/**
 * 定价规则出口：各实现按登记顺序合并，同一 (厂商, 模型模式, 计费项, 单位) 以先命中为准。
 *
 * <p>与目录 / 指标出口同一套口径：<b>合并</b>而不是「第一个命中算数」。定价数据分成
 * 多份来源（登记表静态规则、官方价格页抓取、厂商账单），某个来源没给某个计费项时，
 * 其余来源的值仍然可用；单个实现抛异常只丢它自己那份，不影响整体。</p>
 *
 * @author CH
 * @since 4.0.0.56
 */
@Slf4j
public final class ProviderPricings {

    private static volatile List<ProviderPricingProvider> cached;

    /**
     * 工具类，禁止实例化。
     */
    private ProviderPricings() {
    }

    /**
     * 全部实现。
     *
     * @return 实现列表
     */
    public static List<ProviderPricingProvider> providers() {
        List<ProviderPricingProvider> current = cached;
        if (CollectionUtils.isEmpty(current)) {
            current = SpiProviders.list(ProviderPricingProvider.class);
            cached = current;
        }
        return current;
    }

    /**
     * 查一家厂商的定价规则（不要求上游地址）。
     *
     * @param platform 平台类型
     * @return 规则列表（未收录为空）
     */
    public static List<ProviderPricingRule> of(String platform) {
        return of(platform, null);
    }

    /**
     * 查一家厂商的定价规则（各实现合并）。
     *
     * @param platform 平台类型
     * @param baseUrl  上游基础地址，可为 null（只按厂商标识匹配）
     * @return 规则列表（未收录为空）
     */
    public static List<ProviderPricingRule> of(String platform, String baseUrl) {
        List<ProviderPricingRule> merged = Collections.emptyList();
        for (ProviderPricingProvider provider : providers()) {
            try {
                merged = union(merged, provider.query(platform, baseUrl));
            } catch (Exception e) {
                log.debug("[provider-pricing] 实现[{}]查询失败 platform={} cause={}",
                        provider.name(), platform, e.getMessage());
            }
        }
        return merged;
    }

    /**
     * 点击同步时刷新价格（实现按顺序取第一个有实时抓取能力的来源）。
     *
     * @param platform 平台类型
     * @param baseUrl  上游基础地址
     * @return 刷新结果；没有实时实现时 supported=false
     */
    public static ProviderPricingRefresh refresh(String platform, String baseUrl) {
        for (ProviderPricingProvider provider : providers()) {
            try {
                ProviderPricingRefresh refresh = provider.refresh(platform, baseUrl);
                if (refresh != null && refresh.isSupported()) {
                    return refresh;
                }
            } catch (Exception e) {
                log.debug("[provider-pricing] 实现[{}]实时抓取失败 platform={} cause={}",
                        provider.name(), platform, e.getMessage());
            }
        }
        return ProviderPricingRefresh.unsupported();
    }

    /**
     * 过滤出命中指定模型的规则。
     *
     * @param rules   全部规则
     * @param modelId 模型标识
     * @return 命中规则
     */
    public static List<ProviderPricingRule> forModel(List<ProviderPricingRule> rules, String modelId) {
        if (CollectionUtils.isEmpty(rules)) {
            return Collections.emptyList();
        }
        List<ProviderPricingRule> hits = new ArrayList<>(rules.size());
        for (ProviderPricingRule rule : rules) {
            if (rule.matches(modelId)) {
                hits.add(rule);
            }
        }
        return hits;
    }

    /**
     * 把按百万 token 的定价规则回填到模型的价格字段。
     *
     * <p>为什么需要回填：规则登记表与官方价格页只表达「计费项 → 单价」（
     * {@code input_cache_miss} / {@code output} / {@code input_cache_hit} /
     * {@code input_cache_write}），而价格页与指标库读的是 {@code ProviderModelInfo}
     * 的四个 {@code price*PerMusd}。不回填时规则只落在 {@code pricing_rules} 里，
     * 公开目录没收录的模型（{@code gpt-6.2-sol} 这类）在价格页仍然显示「未知」。</p>
     *
     * <p>覆盖口径：</p>
     * <ul>
     *   <li>只认 {@code unit=token} 且币种为 USD（未声明币种按 USD 处理）的规则，
     *       单价按 {@code quantity} 折算成每百万 token；其它计费项（按次、按张、按秒）
     *       不进价格字段。</li>
     *   <li><b>不覆盖真实报价</b>：字段已有非零值时不改；公开目录把订阅打包写成
     *       {@code 0/0} 的模型视为「无价」，允许用规则价替换（与
     *       {@code ModelsDevModelMetricsProvider} 的 0/0 判无价同口径）。</li>
     *   <li>峰谷价取 {@code standardPrice}，缺省回落 {@code offPeakPrice}（低谷价更接近
     *       常态支出），再缺省才用 {@code peakPrice}。</li>
     * </ul>
     *
     * @param rules  定价规则，可为 null
     * @param models 待回填的模型，可为 null
     * @return 实际写入字段的模型数（只统计至少补了一个字段的模型）
     */
    public static int applyToModels(List<ProviderPricingRule> rules, Collection<ProviderModelInfo> models) {
        if (CollectionUtils.isEmpty(rules) || CollectionUtils.isEmpty(models)) {
            return 0;
        }
        Map<String, List<ProviderPricingRule>> byModel = indexByModel(rules, models);
        if (byModel.isEmpty()) {
            return 0;
        }
        int touched = 0;
        for (ProviderModelInfo model : models) {
            if (model == null) {
                continue;
            }
            List<ProviderPricingRule> hits = null;
            if (model.getId() != null) {
                hits = byModel.get(normalizeModel(model.getId()));
            }
            if (hits == null && model.getName() != null) {
                hits = byModel.get(normalizeModel(model.getName()));
            }
            if (hits == null) {
                continue;
            }
            boolean unpriced = isUnpriced(model);
            boolean changed = false;
            for (ProviderPricingRule rule : hits) {
                Double price = perMillionUsd(rule);
                if (price == null) {
                    continue;
                }
                String item = rule.getItem() == null ? "" : rule.getItem().trim().toLowerCase(Locale.ROOT);
                switch (item) {
                    case "input_cache_miss" -> changed |= fillInput(model, price, unpriced);
                    case "output" -> changed |= fillOutput(model, price, unpriced);
                    case "input_cache_hit" -> changed |= fillCacheHit(model, price, unpriced);
                    case "input_cache_write" -> changed |= fillCacheWrite(model, price, unpriced);
                    default -> {
                        // 其它计费项（按次 / 按张 / 按秒）没有对应的 per-musd 字段，忽略
                    }
                }
            }
            if (changed) {
                touched++;
            }
        }
        return touched;
    }

    /**
     * 按规则补齐目录里缺失的模型。
     *
     * <p>为什么需要：登记表的模型清单来自厂商公开目录（models.dev），而第三方插件目录
     * 常比公开目录新——插件已经上架 {@code gpt-6.2-sol} 这类模型时，公开目录里还没有
     * 这一行。此时规则价无处可挂，价格页只能显示「未知」。这里把「只在规则里出现、
     * 目录没有」的模型补成目录条目，让价格能被看到。</p>
     *
     * <p>只补 {@code unit=token} 的模型级规则：{@code *} 是厂商级计费口径（按页、按次），
     * 不能反推成模型清单；按次 / 按张计费的规则同样不是模型价。</p>
     *
     * <p>补出来的模型只带 id / 展示名与价格，上下文窗口、模态、能力位一律留空——
     * 这些字段没有真实来源，编一个数字比空着更糟。</p>
     *
     * @param rules 定价规则，可为 null
     * @param known 目录已收录的模型 id，可为 null
     * @return 需要追加的模型（按规则顺序去重）；没有可补的返回空列表
     */
    public static List<ProviderModelInfo> missingModels(List<ProviderPricingRule> rules, Collection<String> known) {
        if (CollectionUtils.isEmpty(rules)) {
            return Collections.emptyList();
        }
        Set<String> present = new HashSet<>(Math.max(16, known == null ? 0 : known.size() * 2));
        if (known != null) {
            for (String id : known) {
                if (id != null && !id.isBlank()) {
                    present.add(normalizeModel(id));
                }
            }
        }
        Map<String, ProviderModelInfo> created = new LinkedHashMap<>(Math.max(8, rules.size()));
        for (ProviderPricingRule rule : rules) {
            if (rule == null || perMillionUsd(rule) == null) {
                continue;
            }
            String pattern = rule.getModelPattern();
            if (pattern == null || pattern.isBlank() || pattern.contains("*")) {
                continue;
            }
            String id = pattern.trim();
            String key = normalizeModel(id);
            if (key.isEmpty() || present.contains(key)) {
                continue;
            }
            ProviderModelInfo model = created.computeIfAbsent(key, name -> {
                ProviderModelInfo info = new ProviderModelInfo();
                info.setId(id);
                info.setName(id);
                return info;
            });
            // 只回填价格字段；上下文窗口 / 模态 / 能力位没有真实来源，保持未收录
            applyToModels(List.of(rule), List.of(model));
        }
        return new ArrayList<>(created.values());
    }

    /**
     * 把一份定价规则应用到模型清单：先回填价格，再补上目录没有、规则有的模型。
     *
     * <p>这是「规则 → 模型价格」的唯一入口。目录读取和渠道同步都必须走它，原因有二：</p>
     * <ul>
     *   <li>价格页 / 指标库只认模型行的 {@code price*PerMusd}，规则本身不进价格列，
     *       只登记规则等于价格页看不到；</li>
     *   <li>点击同步时会用实时抓取的规则<b>整体替换</b>目录自带的规则，若只在目录
     *       读取阶段回填，替换后的新规则就不会生效（模型价停在静态规则的旧值）。</li>
     * </ul>
     *
     * <p>补出来的模型只带标识与价格，上下文窗口、模态、能力位保持未收录——这些字段
     * 没有真实来源，编造比留空更糟。</p>
     *
     * @param rules  定价规则，可为 null
     * @param models 模型清单（就地回填，并可能追加条目），可为 null
     * @return 追加的模型数；清单为 null 或规则为空时返回 0
     */
    public static int applyPricing(List<ProviderPricingRule> rules, List<ProviderModelInfo> models) {
        if (models == null || models.isEmpty() || CollectionUtils.isEmpty(rules)) {
            return 0;
        }
        applyToModels(rules, models);
        List<String> known = new ArrayList<>(models.size());
        for (ProviderModelInfo model : models) {
            if (model != null && model.getId() != null) {
                known.add(model.getId());
            }
        }
        List<ProviderModelInfo> missing = missingModels(rules, known);
        if (missing.isEmpty()) {
            return 0;
        }
        models.addAll(missing);
        return missing.size();
    }

    /**
     * 按模型标识（含归一化键）给规则建索引，避免每个模型都全表扫描。
     *
     * <p>只索引「非通配」模式：{@code *} 规则表示厂商级统一计费（如 DeepSeek 的
     * 文件解析按页），套到具体模型价格上会误伤，价格字段只认模型级规则。</p>
     *
     * @param rules  全部规则
     * @param models 待回填模型（用于同时索引展示名）
     * @return 归一化模型名 → 规则
     */
    private static Map<String, List<ProviderPricingRule>> indexByModel(List<ProviderPricingRule> rules,
                                                                       Collection<ProviderModelInfo> models) {
        Set<String> names = new HashSet<>(Math.max(16, models.size() * 2));
        for (ProviderModelInfo model : models) {
            if (model == null) {
                continue;
            }
            if (model.getId() != null && !model.getId().isBlank()) {
                names.add(normalizeModel(model.getId()));
            }
            if (model.getName() != null && !model.getName().isBlank()) {
                names.add(normalizeModel(model.getName()));
            }
        }
        Map<String, List<ProviderPricingRule>> index = new LinkedHashMap<>(Math.max(16, rules.size()));
        for (ProviderPricingRule rule : rules) {
            if (rule == null || perMillionUsd(rule) == null) {
                continue;
            }
            String pattern = rule.getModelPattern();
            if (pattern == null || pattern.isBlank() || "*".equals(pattern.trim())) {
                continue;
            }
            for (String name : names) {
                if (rule.matches(name)) {
                    index.computeIfAbsent(name, key -> new ArrayList<>(4)).add(rule);
                }
            }
        }
        return index;
    }

    /**
     * 规则单价折算为 USD / 百万 token。
     *
     * @param rule 规则
     * @return 单价；不是按 token 计费或币种不是 USD 时返回 null
     */
    private static Double perMillionUsd(ProviderPricingRule rule) {
        String unit = rule.getUnit();
        if (unit == null || !"token".equalsIgnoreCase(unit.trim())) {
            return null;
        }
        String currency = rule.getCurrency();
        if (currency != null && !currency.isBlank() && !"USD".equalsIgnoreCase(currency.trim())) {
            return null;
        }
        BigDecimal price = rule.getStandardPrice();
        if (price == null) {
            price = rule.getOffPeakPrice();
        }
        if (price == null) {
            price = rule.getPeakPrice();
        }
        if (price == null) {
            return null;
        }
        BigDecimal quantity = rule.getQuantity();
        if (quantity == null || quantity.signum() <= 0) {
            quantity = BigDecimal.valueOf(1000000L);
        }
        return price.multiply(BigDecimal.valueOf(1000000L))
                .divide(quantity, 10, java.math.RoundingMode.HALF_UP)
                .doubleValue();
    }

    /**
     * 模型是否完全没有报价（四个价格字段都为空或 0）。
     *
     * <p>公开目录把订阅打包 / 限时免费写成 {@code 0/0}，这类 0 不是真实报价，
     * 允许用规则价替换；只要有一个字段是非零，就按「已有真实报价」处理，只补空。</p>
     *
     * @param model 模型
     * @return 无报价返回 true
     */
    private static boolean isUnpriced(ProviderModelInfo model) {
        return isZero(model.getPriceInputPerMusd())
                && isZero(model.getPriceOutputPerMusd())
                && isZero(model.getPriceCacheHitPerMusd())
                && isZero(model.getPriceCacheWritePerMusd());
    }

    /**
     * 空或 0 判定。
     *
     * @param value 价格
     * @return 空或 0 返回 true
     */
    private static boolean isZero(Double value) {
        return value == null || value == 0d;
    }

    /**
     * 补输入价。
     *
     * @param model    模型
     * @param price    单价
     * @param unpriced 模型是否无报价
     * @return 是否写入
     */
    private static boolean fillInput(ProviderModelInfo model, double price, boolean unpriced) {
        if (model.getPriceInputPerMusd() == null || (unpriced && model.getPriceInputPerMusd() == 0d)) {
            model.setPriceInputPerMusd(price);
            return true;
        }
        return false;
    }

    /**
     * 补输出价。
     *
     * @param model    模型
     * @param price    单价
     * @param unpriced 模型是否无报价
     * @return 是否写入
     */
    private static boolean fillOutput(ProviderModelInfo model, double price, boolean unpriced) {
        if (model.getPriceOutputPerMusd() == null || (unpriced && model.getPriceOutputPerMusd() == 0d)) {
            model.setPriceOutputPerMusd(price);
            return true;
        }
        return false;
    }

    /**
     * 补缓存命中价。
     *
     * @param model    模型
     * @param price    单价
     * @param unpriced 模型是否无报价
     * @return 是否写入
     */
    private static boolean fillCacheHit(ProviderModelInfo model, double price, boolean unpriced) {
        if (model.getPriceCacheHitPerMusd() == null || (unpriced && model.getPriceCacheHitPerMusd() == 0d)) {
            model.setPriceCacheHitPerMusd(price);
            return true;
        }
        return false;
    }

    /**
     * 补缓存写入价。
     *
     * @param model    模型
     * @param price    单价
     * @param unpriced 模型是否无报价
     * @return 是否写入
     */
    private static boolean fillCacheWrite(ProviderModelInfo model, double price, boolean unpriced) {
        if (model.getPriceCacheWritePerMusd() == null || (unpriced && model.getPriceCacheWritePerMusd() == 0d)) {
            model.setPriceCacheWritePerMusd(price);
            return true;
        }
        return false;
    }

    /**
     * 模型名归一化（只留小写字母数字），与 {@link ProviderPricingRule#matches(String)} 同口径。
     *
     * @param value 模型名
     * @return 归一化值
     */
    private static String normalizeModel(String value) {
        StringBuilder builder = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) {
                builder.append(ch);
            } else if (ch >= 'A' && ch <= 'Z') {
                builder.append((char) (ch + ('a' - 'A')));
            }
        }
        return builder.toString();
    }

    /**
     * 规则去重后拼接：同一 (厂商, 模型模式, 计费项, 单位) 只保留先到的一条。
     *
     * <p>判断口径与 {@code ProviderPricingRule} 的定位一致——一条规则就是「某个厂商的
     * 某个计费项按某个模式命中的单价」，键相同即重复；价格不同不覆盖，先到的来源优先。</p>
     *
     * @param left  已合并规则，可为 null
     * @param right 新规则，可为 null
     * @return 合并后的新清单（元素不复制，保持不可变来源只读）
     */
    public static List<ProviderPricingRule> union(List<ProviderPricingRule> left,
                                                 List<ProviderPricingRule> right) {
        int leftSize = left == null ? 0 : left.size();
        int rightSize = right == null ? 0 : right.size();
        if (rightSize == 0) {
            return left == null ? Collections.emptyList() : left;
        }
        if (leftSize == 0) {
            return right;
        }
        List<ProviderPricingRule> merged = new ArrayList<>(leftSize + rightSize);
        Set<String> keys = new HashSet<>(Math.max(16, leftSize + rightSize));
        append(left, merged, keys);
        append(right, merged, keys);
        return merged;
    }

    /**
     * 追加规则，跳过已有键。
     *
     * @param source 源规则
     * @param out    结果
     * @param keys   已出现的键
     */
    private static void append(List<ProviderPricingRule> source, List<ProviderPricingRule> out,
                               Set<String> keys) {
        if (source == null) {
            return;
        }
        for (ProviderPricingRule rule : source) {
            if (rule == null) {
                continue;
            }
            if (keys.add(keyOf(rule))) {
                out.add(rule);
            }
        }
    }

    /**
     * 规则去重键。
     *
     * @param rule 规则
     * @return 键
     */
    private static String keyOf(ProviderPricingRule rule) {
        return String.valueOf(rule.getProviderId()) + '|' + rule.getModelPattern() + '|'
                + rule.getItem() + '|' + rule.getUnit();
    }

    /**
     * 实现标识。
     *
     * @return 标识
     */
    public static List<String> kinds() {
        List<String> kinds = new ArrayList<>(4);
        for (ProviderPricingProvider provider : providers()) {
            kinds.add(provider.name());
        }
        return kinds;
    }

    /**
     * 规则总数。
     *
     * @return 条数
     */
    public static int size() {
        int total = 0;
        for (ProviderPricingProvider provider : providers()) {
            total += provider.size();
        }
        return total;
    }
}
