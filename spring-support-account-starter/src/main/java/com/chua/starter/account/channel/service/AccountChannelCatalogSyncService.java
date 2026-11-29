package com.chua.starter.account.channel.service;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.datasearch.provider.model.ProviderModelCatalog;
import com.chua.starter.datasearch.provider.model.ProviderModelInfo;
import com.chua.starter.datasearch.provider.model.ProviderPricingRefresh;
import com.chua.starter.datasearch.provider.support.ProviderModelCatalogs;
import com.chua.starter.datasearch.provider.support.ProviderPricings;
import com.chua.starter.datasearch.provider.support.ProviderProtocolCapabilities;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 渠道公开目录同步：读取目录和实时价格、按已存协议补位、补全渠道模型描述。
 *
 * <p>渠道规则、执行顺序与事务均由本模块负责。消费方通过回调同步自己的指标并返回
 * 分节统计；回调在描述写入之前执行，任一步骤失败均随本次事务回滚。</p>
 *
 * @author CH
 * @since 4.0.0.58
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountChannelCatalogSyncService {

    private final AccountChannelModelService channelModelService;

    /**
     * 按渠道同步公开目录，保留已有描述，仅填补空值。
     *
     * @param provider 渠道行
     * @param syncPricing 消费方的指标写入与计费统计
     * @param capabilityCounts 消费方的目录能力覆盖统计
     * @return 各分节统计
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> sync(SysAccountChannel provider,
                                    Function<ProviderModelCatalog, Map<String, Object>> syncPricing,
                                    Function<ProviderModelCatalog, Map<String, Object>> capabilityCounts) {
        Map<String, Object> out = new LinkedHashMap<>(12);
        out.put("supported", false);
        if (provider == null) {
            out.put("message", "服务商不存在");
            return out;
        }
        ProviderModelCatalog catalog = ProviderModelCatalogs.of(provider.getPlatform(), provider.getBaseUrl());
        if (catalog == null || catalog.getModels() == null || catalog.getModels().isEmpty()) {
            out.put("message", "公开目录未收录该服务商，可用上游 /models 或手工维护模型信息");
            return out;
        }
        out.put("supported", true);
        out.put("source", catalog.getSource());
        out.put("provider", catalog.getProviderId());
        out.put("doc", catalog.getDoc());
        out.put("models", catalog.getModels().size());

        // 点击同步时实时抓官方价格页；抓取失败就不写规则，保留库里的上一次价格。
        ProviderPricingRefresh refresh = ProviderPricings.refresh(
                provider.getPlatform(), provider.getBaseUrl());
        if (refresh.isSupported()) {
            catalog.setPricingRules(refresh.getRules());
            catalog.setPricingLive(refresh.isLive());
            catalog.setPricingFetchedAt(refresh.getFetchedAt());
            catalog.setPricingError(refresh.getError());
        }

        // 流式 / 异步按协议补位，无法判定时保留 null，不能默认成支持。
        String protocol = providerProtocol(provider);
        Boolean streaming = ProviderProtocolCapabilities.supportsStreaming(protocol);
        Boolean asyncSupported = ProviderProtocolCapabilities.supportsAsync(provider.getPlatform(), protocol);
        String streamingSource = ProviderProtocolCapabilities.streamingSource(protocol);
        String asyncSource = ProviderProtocolCapabilities.asyncSource(provider.getPlatform(), protocol);
        for (ProviderModelInfo model : catalog.getModels()) {
            if (model.getStreaming() == null && streaming != null) {
                model.setStreaming(streaming);
                model.setStreamingSource(streamingSource);
            }
            if (model.getAsyncSupported() == null && asyncSupported != null) {
                model.setAsyncSupported(asyncSupported);
                model.setAsyncSource(asyncSource);
            }
        }

        Map<String, Object> pricing = syncPricing.apply(catalog);
        out.put("pricing", pricing);
        out.put("descriptions", syncDescriptions(provider.getProviderId(), catalog));
        out.put("capabilities", capabilityCounts.apply(catalog));
        out.put("pricing_rules", catalog.getPricingRules() == null ? 0 : catalog.getPricingRules().size());
        out.put("pricing_live", catalog.getPricingLive());
        out.put("pricing_fetched_at", catalog.getPricingFetchedAt());
        out.put("pricing_error", catalog.getPricingError());
        out.put("streaming", streaming);
        out.put("streaming_source", streamingSource);
        out.put("async", asyncSupported);
        out.put("async_source", asyncSource);
        log.info("[ProviderSync] provider={} 目录={} 模型={} 说明更新={} 计费新增={}",
                provider.getProviderId(), catalog.getProviderId(), catalog.getModels().size(),
                ((Map<?, ?>) out.get("descriptions")).get("updated"), pricing.get("inserted"));
        return out;
    }

    /**
     * 解析渠道已配置模型中唯一确定的接入协议。
     *
     * @param provider 渠道行
     * @return 小写协议标识；未配置或混装协议时返回 null
     */
    private String providerProtocol(SysAccountChannel provider) {
        if (provider.getProviderId() == null) {
            return null;
        }
        List<SysAccountChannelModel> rows = channelModelService.listAll(provider.getProviderId());
        Set<String> protocols = new LinkedHashSet<>(4);
        for (SysAccountChannelModel row : rows) {
            List<Map<String, Object>> caps = row.getCapabilities();
            if (caps == null) {
                continue;
            }
            for (Map<String, Object> cap : caps) {
                Object protocol = cap == null ? null : cap.get("protocol");
                if (protocol != null && !String.valueOf(protocol).isBlank()) {
                    protocols.add(String.valueOf(protocol).trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return protocols.size() == 1 ? protocols.iterator().next() : null;
    }

    /**
     * 按模型 id、展示名和渠道别名匹配，只补空描述。
     *
     * @param providerId 渠道标识
     * @param catalog 公开目录
     * @return 更新、未变和未匹配的数量
     */
    private Map<String, Object> syncDescriptions(String providerId, ProviderModelCatalog catalog) {
        Map<String, Object> out = new LinkedHashMap<>(6);
        List<SysAccountChannelModel> rows = channelModelService.listAll(providerId);
        Map<String, SysAccountChannelModel> byModel = new HashMap<>(rows.size());
        for (SysAccountChannelModel row : rows) {
            if (row.getModel() != null) {
                byModel.putIfAbsent(row.getModel().toLowerCase(Locale.ROOT), row);
            }
            if (row.getAlias() != null && !row.getAlias().isBlank()) {
                byModel.putIfAbsent(row.getAlias().toLowerCase(Locale.ROOT), row);
            }
        }
        int updated = 0;
        int unchanged = 0;
        int missing = 0;
        long now = System.currentTimeMillis();
        for (ProviderModelInfo model : catalog.getModels()) {
            SysAccountChannelModel row = byModel.get(model.getId().toLowerCase(Locale.ROOT));
            if (row == null && model.getName() != null) {
                row = byModel.get(model.getName().toLowerCase(Locale.ROOT));
            }
            if (row == null) {
                missing++;
                continue;
            }
            String description = model.getDescription();
            if (description == null || description.isBlank()) {
                unchanged++;
                continue;
            }
            boolean hasCurrent = row.getDescription() != null && !row.getDescription().isBlank();
            if (hasCurrent) {
                unchanged++;
                continue;
            }
            if (description.equals(row.getDescription())) {
                unchanged++;
                continue;
            }
            SysAccountChannelModel update = new SysAccountChannelModel();
            update.setProviderId(providerId);
            update.setModel(row.getModel());
            update.setDescription(description.trim());
            update.setUpdatedAt(now);
            updated += channelModelService.updateByKey(update);
        }
        out.put("updated", updated);
        out.put("unchanged", unchanged);
        out.put("missing", missing);
        return out;
    }
}
