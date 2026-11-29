package com.chua.starter.ai.support.manage.service;

import com.chua.common.support.ai.chat.ChatClientIndicator;
import com.chua.common.support.ai.chat.ChatClientSetting;
import com.chua.common.support.ai.chat.indicator.ChatClientIndicators;
import com.chua.common.support.ai.chat.indicator.HttpChatClientIndicator;
import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.account.channel.service.AccountChannelModelMetadataContributor;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.ai.support.util.AiModelMetricKeys;
import com.chua.starter.datasearch.provider.support.ProviderModelMetrics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.chua.starter.account.channel.support.AccountChannelModelInput.intOrNull;

/**
 * AI-owned model metadata enrichment without channel asset writes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChannelModelMetadataService implements AccountChannelModelMetadataContributor {

    /** Model metrics and indicator field mapping. */
    private final SysAiModelMetricsService sysAiModelMetricsService;

    /** 上游目录沿用 AI 指标目录的补空优先级，资产变化判定由账号模块完成。 */
    @Override
    public boolean enrichFromUpstream(SysAccountChannel provider, SysAccountChannelModel model,
                                      Map<String, Object> current, Map<String, Object> metrics, long capturedAt) {
        sysAiModelMetricsService.enrichRowFromMetrics(model, current, metrics,
                "upstream:/models", provider.getBaseUrl(), capturedAt);
        return true;
    }

    /**
     * 用采集到的模型指标补全模型参数。
     *
     * <p>在模型<strong>新增、批量导入或改名后</strong>调用，两级补齐：</p>
     * <ol>
     *   <li>AA 指标（上下文长度、输出上限、价格、各类评分）→ 实体列与 metrics JSON；</li>
     *   <li>服务商指标端点（Models.dev 等 {@link ChatClientIndicator}）→ 按模型名匹配，
     *       回填 family / knowledge / release_date / last_updated / modalities / 能力开关
     *       实体列与 metrics JSON。</li>
     * </ol>
     *
     * <p><b>只在未配置时回填</b>：{@code contextWindow} / {@code maxTokens} 及新增的
     * 指标实体列为 {@code null}（用户未填）才写入；用户已显式配置的值一律保留，不被采集数据覆盖。
     * 指标本身以 {@code putIfNotNull} 写入，采集侧无值时不会产生空字段。</p>
     *
     * @param provider 服务商行（用于解析指标端点）
     * @param model    模型实体（就地修改）
     * @return 是否有字段被回填
     */
    @Override
    public boolean enrichFromMetrics(SysAccountChannel provider, SysAccountChannelModel model) {
        if (model == null || model.getModel() == null || model.getModel().isBlank()) {
            return false;
        }
        Map<String, Object> row = new LinkedHashMap<>(32);
        try {
            ProviderModelMetrics.mergeInto(model.getModel(), row);
        } catch (Exception e) {
            log.debug("[provider-model] 指标补全跳过 model={} 原因={}", model.getModel(), e.getMessage());
            row.clear();
        }
        boolean changed = false;
        if (model.getContextWindow() == null) {
            Integer ctx = intOrNull(row, "context_window_tokens");
            if (ctx != null && ctx > 0) {
                model.setContextWindow(ctx);
                changed = true;
            }
        }
        if (model.getMaxTokens() == null) {
            Integer max = intOrNull(row, "max_output_tokens");
            if (max == null) {
                max = intOrNull(row, "max_tokens");
            }
            if (max != null && max > 0) {
                model.setMaxTokens(max);
                changed = true;
            }
        }
        // 其余指标（价格、评分、能力标记）合并进 metrics 原始列，不覆盖已有键
        Map<String, Object> current = model.getMetrics();
        Map<String, Object> metrics = current == null
                ? new LinkedHashMap<>(32)
                : new LinkedHashMap<>(current);
        for (Map.Entry<String, Object> item : row.entrySet()) {
            String key = item.getKey();
            if (metrics.containsKey(key)) {
                continue;
            }
            if ("context_window_tokens".equals(key) || "max_output_tokens".equals(key)
                    || "max_tokens".equals(key)) {
                // 已映射到实体列，不再重复写入 metrics
                continue;
            }
            metrics.put(key, item.getValue());
        }
        if (!metrics.equals(current)) {
            model.setMetrics(metrics);
            changed = true;
        }
        // 服务商指标端点（Models.dev 等）：按模型名匹配快照，回填指标实体列
        changed |= enrichFromIndicator(provider, model);
        if (changed) {
            log.info("[provider-model] 已用采集指标补全参数 model={} contextWindow={} maxTokens={}",
                    model.getModel(), model.getContextWindow(), model.getMaxTokens());
        }
        return changed;
    }

    /**
     * 按模型名从服务商指标端点查指标快照（新增/编辑模型页「自动获取」用）。
     *
     * <p>精确匹配 → 归一化键匹配 → 归一化前缀包含匹配三级；未收录返回 null。</p>
     *
     * @param provider  服务商行
     * @param modelName 模型名
     * @return 指标快照（Models.dev 等 indicator 的标准键），未找到返回 null
     */
    public Map<String, Object> findIndicatorMetrics(SysAccountChannel provider, String modelName) {
        try {
            ChatClientIndicator indicator = resolveIndicator(provider);
            if (indicator == null) {
                return null;
            }
            Map<String, Map<String, Object>> all = indicator.modelMetrics();
            if (CollectionUtils.isEmpty(all)) {
                return null;
            }
            if (modelName == null || modelName.isBlank()) {
                return null;
            }
            Map<String, Object> hit = all.get(modelName);
            if (hit == null) {
                String key = AiModelMetricKeys.normalizeKey(modelName);
                if (key != null && !key.isBlank()) {
                    hit = all.get(key);
                    if (hit == null) {
                        for (Map.Entry<String, Map<String, Object>> e : all.entrySet()) {
                            if (key.equals(AiModelMetricKeys.normalizeKey(e.getKey()))) {
                                hit = e.getValue();
                                break;
                            }
                        }
                    }
                }
            }
            return hit;
        } catch (Exception e) {
            log.debug("[provider-model] 指标快照查询跳过 model={} 原因={}", modelName, e.getMessage());
            return null;
        }
    }

    /**
     * 从服务商指标端点（Models.dev 等）按模型名回填指标实体列与 metrics JSON。
     *
     * <p>复用 {@link SysAiModelMetricsService#enrichRowFromMetrics}：与价格同步
     * 走同一套口径（family / knowledge / release_date / last_updated / modalities /
     * open_weights / attachment / reasoning / tool_call / temperature_supported），
     * 仅在实体列为空时回填。指标端点不可用或未收录该模型时返回 false。</p>
     *
     * @param provider 服务商行
     * @param model    模型实体（就地修改）
     * @return 是否回填了指标实体列
     */
    private boolean enrichFromIndicator(SysAccountChannel provider, SysAccountChannelModel model) {
        try {
            Map<String, Object> hit = findIndicatorMetrics(provider, model.getModel());
            if (CollectionUtils.isEmpty(hit)) {
                return false;
            }
            Map<String, Object> current = model.getMetrics() == null
                    ? new LinkedHashMap<>(32)
                    : new LinkedHashMap<>(model.getMetrics());
            ChatClientIndicator indicator = resolveIndicator(provider);
            Long capturedAt = indicator == null ? null : indicator.capturedAt();
            sysAiModelMetricsService.enrichRowFromMetrics(model, current, hit,
                    indicator == null ? null : indicator.source(),
                    indicator == null ? null : indicator.sourceUrl(),
                    capturedAt == null ? System.currentTimeMillis() : capturedAt);
            return true;
        } catch (Exception e) {
            log.debug("[provider-model] 指标端点回填跳过 model={} 原因={}", model.getModel(), e.getMessage());
            return false;
        }
    }

    /**
     * 按服务商平台解析对应的 {@link ChatClientIndicator}。
     *
     * <p>使用统一的
     * {@link com.chua.common.support.ai.chat.indicator.ChatClientIndicators} 解析，
     * 与 {@code ChatClient.indicator()} 走同一套映射，避免前后端登记不一致。</p>
     *
     * @param entity 供应商行
     * @return indicator 实现或 空
     */
    public ChatClientIndicator resolveIndicator(SysAccountChannel entity) {
        ChatClientSetting setting = buildSettingForIndicator(entity);
        ChatClientIndicator indicator = ChatClientIndicators.of(setting);
        if (indicator != null) {
            return indicator;
        }
        String metricsUrl = extraString(entity.getExtra(), "metrics_url");
        if (com.chua.common.support.utils.StringUtils.isNotBlank(metricsUrl)) {
            return new HttpChatClientIndicator(setting);
        }
        return null;
    }

    /**
     * 组装供 indicator 使用的最小 {@link ChatClientSetting}。
     * @param entity 参数
     * @return 返回值
    */
    private ChatClientSetting buildSettingForIndicator(SysAccountChannel entity) {
        Map<String, String> extraHeaders = extractExtraHeaders(entity.getExtra());
        String platform = entity.getPlatform();
        if (platform == null || platform.isBlank()) {
            platform = entity.getProviderId();
        }
        return ChatClientSetting.builder()
                .provider(platform)
                .appKey(firstApiKey(entity))
                .baseUrl(entity.getBaseUrl())
                .extraHeaders(extraHeaders)
                .authScheme(entity.getAuthScheme())
                .authHeader(extraString(entity.getExtra(), "auth_header"))
                .authPrefix(extraString(entity.getExtra(), "auth_prefix"))
                .metricsUrl(extraString(entity.getExtra(), "metrics_url"))
                .proxy(entity.getProxy())
                .build();
    }

    /**
     * 取服务商自身凭证中的第一个 API Key（无则返回 {@code null}）。 <p>复用 {@link #extractApiKey(Map)} 的既有逻辑。</p>
     * @param entity 参数
     * @return 返回值
    */
    private String firstApiKey(SysAccountChannel entity) {
        return extractApiKey(entity.getCredentials());
    }

    /**
     * 从 extra 中读取字符串值（extra 为 {@code null} 或键不存在时返回 {@code null}）。
     * @param Map<String 参数
     * @param extra 参数
     * @param key 字符串
     * @return 返回值
    */
    public static String extraString(Map<String, Object> extra, String key) {
        return com.chua.starter.account.channel.support.ChannelRequestMetadata.extraString(extra, key);
    }

    /**
    /**
     * 从 extra 的 {@code custom_headers} 字段提取附加请求头 Map；无则返回 {@code null}。
     * @param Map<String 参数
     * @param extra 参数
     * @return 返回值
    */
    public static Map<String, String> extractExtraHeaders(Map<String, Object> extra) {
        return com.chua.starter.account.channel.support.ChannelRequestMetadata.extractExtraHeaders(extra);
    }

    /**
     * 从凭证 映射 中提取 API Key，兼容 api_Key（字符串）与 api_Key（数组）两种形态。
     *
     * @param credentials 凭证 映射（可能为 空）
     * @return API Key 或 空
     */
    public String extractApiKey(Map<String, Object> credentials) {
        return com.chua.starter.account.channel.support.ChannelRequestMetadata.extractApiKey(credentials);
    }
}
