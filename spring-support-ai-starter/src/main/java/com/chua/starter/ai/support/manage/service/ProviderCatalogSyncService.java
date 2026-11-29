package com.chua.starter.ai.support.manage.service;

import com.chua.starter.account.channel.service.AccountChannelCatalogSyncService;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.datasearch.provider.model.ProviderModelCatalog;
import com.chua.starter.datasearch.provider.model.ProviderModelInfo;
import com.chua.starter.datasearch.provider.model.ProviderPricingRule;
import com.chua.starter.datasearch.provider.model.PriceWindow;
import com.chua.starter.datasearch.provider.support.ProviderPricings;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.chua.common.support.utils.CollectionUtils;

/**
 * 公开目录的指标适配：把目录价格与能力字段写入指标库并统计覆盖情况。
 *
 * <p>与「同步」里另外两节的边界：</p>
 * <ul>
 *   <li>上游 {@code /models}：描述与价格优先用它，因为它反映的是当前中转站 / 网关的
 *       真实目录；</li>
 *   <li>本类：在上游目录拿不到、或字段缺失时补位 —— 说明、上下文窗口、输出上限、
 *       多模态、工具调用 / 思考 / 附件 / 温度等能力位，以及计费标准；</li>
 *   <li>价格写 {@code sys_ai_model_metrics}（已有价格不覆盖，来源标记为
 *       {@code models.dev}），能力位走模型指标回填链路，只补空值。</li>
 * </ul>
 *
 * <p>目录读取、协议补位、渠道描述更新、执行顺序及事务由
 * {@link AccountChannelCatalogSyncService} 负责，本类只提供指标分节回调。</p>
 *
 * @author CH
 * @since 4.0.0.55
 */
@Service
@RequiredArgsConstructor
public class ProviderCatalogSyncService {

    /**
     * 目录数据源标识（写到指标行 source）
     */
    private static final String SOURCE = "models.dev";

    private final AccountChannelCatalogSyncService channelCatalogSyncService;

    private final SysAiModelMetricsService metricsService;

    /**
     * 按服务商同步模型目录。
     *
     * <p>说明只补空值：上游 {@code /models} 已经写过的文本（或管理员手写）不覆盖，
     * 避免公开目录的英文说明盖掉更贴近渠道的文案。</p>
     *
     * @param provider 服务商行
     * @return 各分节统计
     */
    public Map<String, Object> sync(SysAccountChannel provider) {
        return channelCatalogSyncService.sync(provider,
                catalog -> syncPricing(provider, catalog), this::capabilityCounts);
    }

    /**
     * 同步目录指标并返回计费分节统计。
     *
     * @param provider 渠道行
     * @param catalog 已读取并完成协议补位的目录
     * @return 指标写入统计
     */
    private Map<String, Object> syncPricing(SysAccountChannel provider, ProviderModelCatalog catalog) {
        List<Map<String, Object>> rows = new ArrayList<>(catalog.getModels().size());
        for (ProviderModelInfo model : catalog.getModels()) {
            Map<String, Object> metrics = metricsOf(model, catalog.getPricingRules());
            if (metrics.isEmpty()) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>(4);
            row.put("id", model.getId());
            row.put("metrics", metrics);
            rows.add(row);
        }
        SysAiModelMetricsService.UpstreamPricingResult pricing =
                metricsService.syncUpstreamPricing(provider.getProviderId(), rows, catalog.getDoc(), SOURCE);
        Map<String, Object> pricingOut = new LinkedHashMap<>(6);
        pricingOut.put("updated", pricing.getUpdated());
        pricingOut.put("inserted", pricing.getInserted());
        pricingOut.put("provider_models", pricing.getProviderModels());
        pricingOut.put("source", SOURCE);
        pricingOut.put("rules_count", catalog.getPricingRules() == null ? 0 : catalog.getPricingRules().size());
        return pricingOut;
    }

    /**
     * 能力位覆盖统计（目录里有值的模型数）。
     *
     * @param catalog 目录
     * @return 统计
     */
    private Map<String, Object> capabilityCounts(ProviderModelCatalog catalog) {
        int reasoning = 0;
        int toolCall = 0;
        int attachment = 0;
        int context = 0;
        int priced = 0;
        int streaming = 0;
        int async = 0;
        for (ProviderModelInfo model : catalog.getModels()) {
            if (Boolean.TRUE.equals(model.getReasoning())) {
                reasoning++;
            }
            if (Boolean.TRUE.equals(model.getToolCall())) {
                toolCall++;
            }
            if (Boolean.TRUE.equals(model.getAttachment())) {
                attachment++;
            }
            if (model.getContextWindow() != null) {
                context++;
            }
            if (model.getPriceInputPerMusd() != null || model.getPriceOutputPerMusd() != null) {
                priced++;
            }
            if (Boolean.TRUE.equals(model.getStreaming())) {
                streaming++;
            }
            if (Boolean.TRUE.equals(model.getAsyncSupported())) {
                async++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>(8);
        out.put("models", catalog.getModels().size());
        out.put("reasoning", reasoning);
        out.put("tool_call", toolCall);
        out.put("attachment", attachment);
        out.put("context_window", context);
        out.put("priced", priced);
        out.put("streaming", streaming);
        out.put("async", async);
        return out;
    }

    /**
     * 单条目录模型 → 指标键（与模型指标配置表、模型行回填链路同一套键名）。
     *
     * <p>流式 / 异步不进这里：{@code sys_ai_model_metrics} 是定列表，
     * 没有对应列，写进来会被静默丢弃；这两项按服务商维度在同步报告里回传。</p>
     *
     * @param model 目录模型
     * @param rules 厂商定价规则（峰谷 / 按 N 次）
     * @return 指标
     */
    private Map<String, Object> metricsOf(ProviderModelInfo model, List<ProviderPricingRule> rules) {
        Map<String, Object> metrics = new LinkedHashMap<>(24);
        put(metrics, "price_input_per_musd", model.getPriceInputPerMusd());
        put(metrics, "price_output_per_musd", model.getPriceOutputPerMusd());
        put(metrics, "price_cache_hit_per_musd", model.getPriceCacheHitPerMusd());
        put(metrics, "price_cache_write_per_musd", model.getPriceCacheWritePerMusd());
        put(metrics, "context_window_tokens", model.getContextWindow());
        put(metrics, "max_output_tokens", model.getMaxOutputTokens());
        put(metrics, "reasoning", model.getReasoning());
        put(metrics, "function_calling", model.getToolCall());
        put(metrics, "streaming", model.getStreaming());
        put(metrics, "async", model.getAsyncSupported());
        put(metrics, "attachment", model.getAttachment());
        put(metrics, "temperature", model.getTemperature());
        put(metrics, "open_weights", model.getOpenWeights());
        put(metrics, "knowledge_cutoff", model.getKnowledge());
        put(metrics, "release_date", model.getReleaseDate());
        put(metrics, "last_updated", model.getLastUpdated());
        put(metrics, "description", model.getDescription());
        List<String> inputs = model.getInputModalities();
        if (CollectionUtils.isNotEmpty(inputs)) {
            // 模态列表原样保留：布尔位表达不了 vector / file，前端「输入」列需要原始列表
            metrics.put("input_modalities", new ArrayList<>(inputs));
            put(metrics, "image_input", inputs.contains("image"));
            put(metrics, "audio_input", inputs.contains("audio"));
            put(metrics, "video_input", inputs.contains("video"));
            put(metrics, "pdf_input", inputs.contains("pdf"));
        }
        if (model.getOutputModalities() != null) {
            metrics.put("output_modalities", model.getOutputModalities());
        }
        List<ProviderPricingRule> hits = ProviderPricings.forModel(rules, model.getId());
        // 官方价格页写的是展示名（如 Claude Opus 5.5 / GPT-6 Astra），目录 id 是 slug；
        // 先按 id 精确匹配，再按展示名匹配，避免为了对齐 id 在解析器里写厂商映射。
        if (hits.isEmpty() && model.getName() != null && !model.getName().isBlank()) {
            hits = ProviderPricings.forModel(rules, model.getName());
        }
        if (!hits.isEmpty()) {
            List<Map<String, Object>> ruleMaps = new ArrayList<>(hits.size());
            for (ProviderPricingRule rule : hits) {
                ruleMaps.add(pricingRuleMap(rule));
            }
            metrics.put("pricing_rules", ruleMaps);
        }
        return metrics;
    }

    /**
     * 定价规则 → 下划线键 Map（落 metrics JSON 与 TEXT 列，前端直接读）。
     *
     * @param rule 规则
     * @return Map
     */
    private static Map<String, Object> pricingRuleMap(ProviderPricingRule rule) {
        Map<String, Object> map = new LinkedHashMap<>(16);
        put(map, "provider_id", rule.getProviderId());
        put(map, "model_pattern", rule.getModelPattern());
        put(map, "item", rule.getItem());
        put(map, "unit", rule.getUnit());
        put(map, "quantity", rule.getQuantity());
        put(map, "peak_price", rule.getPeakPrice());
        put(map, "off_peak_price", rule.getOffPeakPrice());
        put(map, "standard_price", rule.getStandardPrice());
        put(map, "currency", rule.getCurrency());
        put(map, "off_peak_policy", rule.getOffPeakPolicy());
        put(map, "note", rule.getNote());
        put(map, "source_url", rule.getSourceUrl());
        put(map, "verified", rule.getVerified());
        put(map, "fetched_at", rule.getFetchedAt());
        if (rule.getPeakWindows() != null && !rule.getPeakWindows().isEmpty()) {
            List<Map<String, Object>> windows = new ArrayList<>(rule.getPeakWindows().size());
            for (PriceWindow window : rule.getPeakWindows()) {
                Map<String, Object> row = new LinkedHashMap<>(4);
                put(row, "timezone", window.getTimezone());
                put(row, "weekdays", window.getWeekdays());
                put(row, "start_minute", window.getStartMinute());
                put(row, "end_minute", window.getEndMinute());
                windows.add(row);
            }
            map.put("peak_windows", windows);
        }
        return map;
    }

    /**
     * 非空写入。
     *
     * @param map   目标
     * @param key   键
     * @param value 值
     */
    private static void put(Map<String, Object> map, String key, Object value) {
        if (value != null) {
            map.put(key, value);
        }
    }
}
