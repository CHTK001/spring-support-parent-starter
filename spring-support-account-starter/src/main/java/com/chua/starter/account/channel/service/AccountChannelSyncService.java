package com.chua.starter.account.channel.service;

import com.chua.common.support.ai.chat.indicator.ChatClientIndicators;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.account.channel.support.ChannelDirectoryAuth;
import com.chua.starter.account.channel.support.ChannelModelDirectoryRequest;
import com.chua.starter.account.channel.support.ChannelManagementException;
import com.chua.starter.account.common.ApiErrorCode;
import com.chua.starter.datasearch.provider.limit.ProviderLimitCollector;
import com.chua.starter.datasearch.provider.limit.ProviderLimitContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.chua.starter.account.channel.support.ChannelRequestMetadata.extraString;
import static com.chua.starter.account.channel.support.ChannelRequestMetadata.extractApiKey;
import static com.chua.starter.account.channel.support.ChannelRequestMetadata.extractExtraHeaders;

/**
 * 渠道同步的提交、查询、分节顺序与事务边界。
 *
 * <p>上游目录、限制和模型描述属于渠道业务；宿主指标与余额快照通过
 * {@link Sections} 参与同一事务。未装配宿主适配时，渠道同步与公开目录仍可独立执行。</p>
 *
 * @author CH
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountChannelSyncService {

    /** 渠道读取与扩展信息写入。 */
    private final AccountChannelService accountChannelService;
    /** 渠道模型查询与描述更新。 */
    private final AccountChannelModelService accountChannelModelService;
    /** 同一次上游目录请求及响应头。 */
    private final AccountChannelModelDirectoryService channelModelDirectory;
    /** 公开目录规则与模型元数据更新。 */
    private final AccountChannelCatalogSyncService catalogSyncService;
    /** 有界异步任务注册表。 */
    private final AccountChannelSyncTaskService providerSyncTaskService;
    /** 提交时才解析事务代理，异步执行不绕过事务切面。 */
    private final ObjectProvider<AccountChannelSyncService> selfProvider;
    /** 宿主可选的指标与余额快照适配。 */
    private final ObjectProvider<Sections> sectionsProvider;

    /**
     * 提交同步，先校验渠道再解析事务代理，保留严格布尔参数口径。
     * @param providerId 渠道标识
     * @param body 可选的 try_fix 与 overwrite_descriptions
     * @return 任务标识与提交状态
     */
    public Map<String, Object> submit(String providerId, Map<String, Object> body) {
        accountChannelService.require(providerId);
        boolean tryFix = body != null && Boolean.TRUE.equals(body.get("try_fix"));
        boolean overwriteDescriptions = body != null
                && Boolean.TRUE.equals(body.get("overwrite_descriptions"));
        AccountChannelSyncService self = selfProvider.getObject();
        AccountChannelSyncTaskService.SyncTask task = providerSyncTaskService.submit(providerId,
                () -> self.runProviderSync(providerId, tryFix, overwriteDescriptions));
        Map<String, Object> out = new LinkedHashMap<>(8);
        out.put("provider_id", providerId);
        out.put("task_id", task.getTaskId());
        out.put("status", task.getStatus().name());
        out.put("submitted_at", task.getSubmittedAt());
        return out;
    }

    /**
     * 查询任务，仅读取注册表，不触发过期清理。
     * @param taskId 任务标识
     * @return 状态、时间及可用的结果或错误
     */
    public Map<String, Object> task(String taskId) {
        AccountChannelSyncTaskService.SyncTask task = providerSyncTaskService.get(taskId);
        if (task == null) {
            throw new ChannelManagementException(ApiErrorCode.NOT_FOUND, "同步任务不存在或已过期: " + taskId);
        }
        Map<String, Object> out = new LinkedHashMap<>(10);
        out.put("task_id", task.getTaskId());
        out.put("provider_id", task.getProviderId());
        out.put("status", task.getStatus().name());
        out.put("submitted_at", task.getSubmittedAt());
        out.put("started_at", task.getStartedAt());
        out.put("finished_at", task.getFinishedAt());
        if (task.getResult() != null) {
            out.put("result", task.getResult());
        }
        if (task.getError() != null) {
            out.put("error", task.getError());
        }
        return out;
    }

    /**
     * 同步主流程，渠道写入和宿主回调共享事务。
     * @param providerId 渠道标识
     * @param tryFix 上游拉取失败时是否尝试修正地址
     * @param overwriteDescriptions 是否覆盖已有模型描述
     * @return 按限制、描述、计费、目录和余额排序的结果
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> runProviderSync(String providerId, boolean tryFix,
                                               boolean overwriteDescriptions) {
        SysAccountChannel entity = accountChannelService.require(providerId);
        long now = System.currentTimeMillis();
        Map<String, Object> out = new LinkedHashMap<>(10);
        out.put("provider_id", providerId);
        out.put("synced_at", now);

        List<Map<String, Object>> upstreamModels = new ArrayList<>(0);
        String fetchError = null;
        try {
            Map<String, Object> upstream = channelModelDirectory.fetch(new ChannelModelDirectoryRequest(
                    entity.getPlatform(), entity.getBaseUrl(), entity.getCredentials(),
                    ChannelDirectoryAuth.of(entity.getAuthScheme(), entity.getExtra()),
                    entity.getProxy(), tryFix, entity.getExtra(), entity.getProviderId()));
            if (upstream.get("models") instanceof List<?> raw) {
                for (Object item : raw) {
                    if (item instanceof Map<?, ?>) {
                        upstreamModels.add(uncheckedCast(item));
                    }
                }
            }
        } catch (Exception e) {
            fetchError = e.getMessage() == null ? e.toString() : e.getMessage();
        }
        // 响应头在请求线程取走即清，不能遗留给线程池中的下一次同步。
        Map<String, List<String>> headers = channelModelDirectory.takeUpstreamHeaders();
        out.put("models", upstreamModels.size());

        Map<String, Object> limits = syncProviderLimits(entity, headers);
        out.put("limits", limits);
        out.put("descriptions", syncProviderDescriptions(entity, upstreamModels,
                overwriteDescriptions, fetchError, now));
        Sections sections = sectionsProvider.getIfAvailable();
        out.put("pricing", sections == null ? Map.of("supported", false)
                : sections.pricing(entity, upstreamModels, fetchError, limits));
        out.put("catalog", sections == null
                ? catalogSyncService.sync(entity, catalog -> Map.of("supported", false),
                        catalog -> Map.of("supported", false))
                : sections.catalog(entity));
        out.put("credit", sections == null
                ? Map.of("supported", false, "message", "未装配余额快照适配，跳过余额同步")
                : sections.credit(entity));
        if (fetchError != null) {
            out.put("fetch_error", fetchError);
        }
        return out;
    }

    /**
     * 探测限制并持久化渠道扩展信息。
     * @param entity 渠道
     * @param headers 本次目录请求的响应头
     * @return 限制来源、计费入口与探测结果
     */
    private Map<String, Object> syncProviderLimits(SysAccountChannel entity, Map<String, List<String>> headers) {
        ProviderLimitContext context = ProviderLimitContext.builder()
                .platform(entity.getPlatform())
                .baseUrl(entity.getBaseUrl())
                .apiKey(extractApiKey(entity.getCredentials()))
                .authScheme(entity.getAuthScheme())
                .authHeader(extraString(entity.getExtra(), "auth_header"))
                .authPrefix(extraString(entity.getExtra(), "auth_prefix"))
                .extraHeaders(extractExtraHeaders(entity.getExtra()))
                .proxy(entity.getProxy())
                .extra(entity.getExtra())
                .responseHeaders(headers)
                .build();
        Map<String, Object> report = ProviderLimitCollector.collect(context);
        report.put("supported", report.get("declared") != null || report.get("observed") != null);
        report.put("pricing_url", ChatClientIndicators.officialPricingUrl(entity.getPlatform()));

        Map<String, Object> extra = entity.getExtra() == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(entity.getExtra());
        extra.put("provider_limits", report);
        accountChannelService.updateExtra(entity.getProviderId(), extra);
        log.info("[ProviderSync] provider={} 限制来源={} declared={} observed={}",
                entity.getProviderId(), report.get("source"),
                report.get("declared") != null, report.get("observed") != null);
        return report;
    }

    /**
     * 上游描述按大小写敏感的 id 优先、name 兜底匹配，默认只补空白。
     * @param entity 渠道
     * @param upstream 上游目录
     * @param overwrite 是否覆盖已有描述
     * @param fetchError 上游错误
     * @param now 本次同步时间
     * @return 更新、未变更与未匹配计数
     */
    private Map<String, Object> syncProviderDescriptions(SysAccountChannel entity,
                                                         List<Map<String, Object>> upstream,
                                                         boolean overwrite, String fetchError, long now) {
        Map<String, Object> out = new LinkedHashMap<>(8);
        int fetched = upstream == null ? 0 : upstream.size();
        out.put("supported", fetchError == null);
        out.put("fetched", fetched);
        out.put("updated", 0);
        out.put("unchanged", 0);
        out.put("missing", 0);
        if (fetchError != null) {
            out.put("message", "拉取上游模型目录失败：" + fetchError);
            return out;
        }
        if (fetched == 0) {
            out.put("message", "上游未返回模型目录");
            return out;
        }
        Map<String, SysAccountChannelModel> existing = new HashMap<>(16);
        for (SysAccountChannelModel row : accountChannelModelService.listAll(entity.getProviderId())) {
            if (row.getModel() != null) {
                existing.put(row.getModel(), row);
            }
        }
        int updated = 0;
        int unchanged = 0;
        int missing = 0;
        for (Map<String, Object> m : upstream) {
            String id = m.get("id") instanceof String s ? s : null;
            String name = m.get("name") instanceof String s ? s : null;
            SysAccountChannelModel row = id == null ? null : existing.get(id);
            if (row == null && name != null) {
                row = existing.get(name);
            }
            if (row == null) {
                missing++;
                continue;
            }
            Object rawDescription = m.get("description");
            String description = rawDescription instanceof String s && !s.isBlank() ? s.trim() : null;
            if (description == null) {
                unchanged++;
                continue;
            }
            boolean hasCurrent = row.getDescription() != null && !row.getDescription().isBlank();
            if (hasCurrent && !overwrite) {
                unchanged++;
                continue;
            }
            if (description.equals(row.getDescription())) {
                unchanged++;
                continue;
            }
            row.setDescription(description);
            row.setUpdatedAt(now);
            accountChannelModelService.updateByKey(row);
            updated++;
        }
        out.put("updated", updated);
        out.put("unchanged", unchanged);
        out.put("missing", missing);
        if (updated == 0) {
            out.put("message", "上游未提供新的模型描述");
        }
        return out;
    }

    /**
     * 已由调用点验证的模型条目转换。
     * @param value 待转换值
     * @param <T> 目标类型
     * @return 原值
     */
    @SuppressWarnings("unchecked")
    private static <T> T uncheckedCast(Object value) {
        return (T) value;
    }

    /** 宿主自有指标、目录指标投影与余额快照分节，不参与渠道规则判定。 */
    public interface Sections {
        /**
         * 写入宿主计费指标。
         * @param entity 渠道
         * @param upstream 上游目录
         * @param fetchError 上游错误
         * @param limits 限制报告
         * @return 计费结果
         */
        Map<String, Object> pricing(SysAccountChannel entity, List<Map<String, Object>> upstream,
                                    String fetchError, Map<String, Object> limits);

        /**
         * 由目录服务同步模型，宿主仅投影自己的指标与能力统计。
         * @param entity 渠道
         * @return 目录结果
         */
        Map<String, Object> catalog(SysAccountChannel entity);

        /**
         * 更新宿主余额快照。
         * @param entity 渠道
         * @return 余额结果
         */
        Object credit(SysAccountChannel entity);
    }
}
