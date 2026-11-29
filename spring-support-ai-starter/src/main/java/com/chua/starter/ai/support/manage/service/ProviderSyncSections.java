package com.chua.starter.ai.support.manage.service;

import com.chua.common.support.ai.chat.ChatClientIndicator;
import com.chua.common.support.ai.chat.indicator.ChatClientIndicators;
import com.chua.starter.account.channel.service.AccountChannelSyncService;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.ai.support.manage.service.ProviderCreditReadService.CreditSyncReport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 渠道同步的 AI 指标与余额快照适配，不编排渠道写入。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProviderSyncSections implements AccountChannelSyncService.Sections {

    /** 模型指标源解析。 */
    private final AiChannelModelMetadataService modelMetadataService;
    /** AI 模型指标与价格。 */
    private final SysAiModelMetricsService sysAiModelMetricsService;
    /** 公开目录的 AI 指标适配。 */
    private final ProviderCatalogSyncService providerCatalogSyncService;
    /** AI 余额快照与刷新。 */
    private final ProviderCreditReadService creditReadService;

    @Override
    public Map<String, Object> pricing(SysAccountChannel entity,
                                       List<Map<String, Object>> upstream,
                                       String fetchError,
                                       Map<String, Object> limits) {
        Map<String, Object> out = new LinkedHashMap<>(12);
        ChatClientIndicator indicator = modelMetadataService.resolveIndicator(entity);
        if (indicator != null) {
            SysAiModelMetricsService.SyncResult result =
                    sysAiModelMetricsService.syncFromIndicator(indicator, entity.getProviderId());
            out.put("supported", true);
            out.put("source", indicator.source());
            out.put("source_url", indicator.sourceUrl());
            out.put("models", indicator.modelMetrics() == null ? 0 : indicator.modelMetrics().size());
            out.put("updated", result.getUpdated());
            out.put("inserted", result.getInserted());
            out.put("provider_models", result.getProviderModels());
        } else {
            out.put("supported", false);
            out.put("source", null);
            out.put("source_url", null);
            out.put("updated", 0);
            out.put("inserted", 0);
            out.put("provider_models", 0);
            out.put("pricing_url", ChatClientIndicators.officialPricingUrl(entity.getPlatform()));
        }
        Object billingBasis = billingBasisOf(limits);
        if (billingBasis != null) {
            out.put("billing_basis", billingBasis);
        }
        if (fetchError == null) {
            SysAiModelMetricsService.UpstreamPricingResult upstreamPricing =
                    sysAiModelMetricsService.replaceUpstreamPricing(entity.getProviderId(), upstream,
                            entity.getBaseUrl(), "upstream:/models");
            Map<String, Object> upstreamRow = new LinkedHashMap<>(4);
            upstreamRow.put("updated", upstreamPricing.getUpdated());
            upstreamRow.put("inserted", upstreamPricing.getInserted());
            upstreamRow.put("provider_models", upstreamPricing.getProviderModels());
            out.put("upstream", upstreamRow);
        } else {
            out.put("upstream_error", fetchError);
        }
        return out;
    }

    @Override
    public Map<String, Object> catalog(SysAccountChannel entity) {
        return providerCatalogSyncService.sync(entity);
    }

    @Override
    public CreditSyncReport credit(SysAccountChannel entity) {
        CreditSyncReport report = creditReadService.refreshProviderCredit(entity);
        if (report != null) {
            log.info("[ProviderSync] provider={} 余额同步完成：{}/{} 个 Key 查到读数",
                    entity.getProviderId(), report.success(), report.keys());
            return report;
        }
        return CreditSyncReport.skipped("没有可用的 Key 或未收录余额口径，跳过余额同步");
    }

    /**
     * 限制声明优先于观测值。
     * @param limits 限制报告
     * @return 计费口径或 null
     */
    private static Object billingBasisOf(Map<String, Object> limits) {
        if (limits == null) {
            return null;
        }
        for (String key : new String[]{"declared", "observed"}) {
            if (limits.get(key) instanceof Map<?, ?> map && map.get("billing_basis") != null) {
                return map.get("billing_basis");
            }
        }
        return null;
    }
}
