package com.chua.starter.account.channel.view;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelConnection;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.account.channel.support.AccountChannelManagementIdentity;
import com.chua.starter.datasearch.provider.support.ProviderRegistries;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 渠道基础响应及凭证展示的唯一投影，运行时字段由宿主按需扩展。
 * @author CH
 */
@Service
@RequiredArgsConstructor
public class AccountChannelView {
    /** 模型资产与指标的组合展示。 */
    private final AccountChannelModelView accountChannelModelView;
    /** 沿用管理宿主的管理员口径。 */
    private final AccountChannelManagementIdentity managementIdentity;
    /** 可选的只读宿主扩展。 */
    private final ObjectProvider<AccountChannelViewContributor> contributors;

    /**
     * 构造渠道响应，保留原字段、密钥计数和管理员可见性。
     * @param provider 渠道实体
     * @param models 模型清单
     * @param connections 已按账号过滤的连接，沿用现有参数契约
     * @return 完整响应
     */
    public Map<String, Object> toResponse(SysAccountChannel provider, List<SysAccountChannelModel> models,
                                          List<SysAccountChannelConnection> connections) {
        Map<String, Object> map = new LinkedHashMap<>(12);
        map.put("provider_id", provider.getProviderId());
        map.put("platform", provider.getPlatform());
        map.put("name", provider.getName());
        map.put("base_url", provider.getBaseUrl());
        var siteDescriptor = ProviderRegistries.find(provider.getPlatform() == null
                ? provider.getProviderId() : provider.getPlatform());
        map.put("website", siteDescriptor == null ? null : siteDescriptor.getWebsite());
        map.put("doc", siteDescriptor == null ? null : siteDescriptor.getDoc());
        contributors.orderedStream().forEach(contributor -> contributor.contribute(provider, map));
        map.put("auth_scheme", provider.getAuthScheme());
        boolean hasCreds = provider.getCredentials() != null && !provider.getCredentials().isEmpty();
        map.put("has_credentials", hasCreds);
        if (hasCreds) {
            Map<String, Object> creds = provider.getCredentials();
            int keyCount = 0;
            String firstKeyMask = "";
            Object singleKey = creds.get("api_key");
            if (singleKey != null && !singleKey.toString().isEmpty()) {
                String[] keys = singleKey.toString().split(",");
                keyCount = keys.length;
                firstKeyMask = maskKey(keys[0].trim());
            }
            Object multiKeys = creds.get("api_keys");
            if (multiKeys instanceof List<?> keys) {
                keyCount = keys.size();
                if (!keys.isEmpty() && keys.getFirst() != null) firstKeyMask = maskKey(keys.getFirst().toString().trim());
            }
            map.put("api_key_count", keyCount);
            map.put("api_key_mask", firstKeyMask);
            if (managementIdentity.isAdmin()) {
                List<String> allKeys = new ArrayList<>();
                if (singleKey != null && !singleKey.toString().isEmpty()) {
                    for (String key : singleKey.toString().split(",")) {
                        String trimmed = key.trim();
                        if (!trimmed.isEmpty()) allKeys.add(trimmed);
                    }
                }
                if (multiKeys instanceof List<?> keys) {
                    for (Object key : keys) {
                        if (key != null && !key.toString().isEmpty()) allKeys.add(key.toString().trim());
                    }
                }
                map.put("api_keys", allKeys);
            }
        }
        List<Map<String, Object>> modelItems = new ArrayList<>(8);
        for (SysAccountChannelModel model : models) modelItems.add(accountChannelModelView.toResponse(provider, model));
        map.put("models", modelItems);
        map.put("enabled", provider.getEnabled());
        if (provider.getBedrockConfig() != null) map.put("bedrock_config", provider.getBedrockConfig());
        map.put("proxy", provider.getProxy());
        map.put("extra", provider.getExtra());
        map.put("sort_order", provider.getSortOrder());
        map.put("created_at", provider.getCreatedAt());
        map.put("updated_at", provider.getUpdatedAt());
        return map;
    }

    /**
     * 密钥只显示前六位和后四位，短密钥全部隐藏。
     * @param key 明文密钥
     * @return 展示掩码
     */
    public static String maskKey(String key) {
        if (key == null || key.length() <= 10) return "****";
        return key.substring(0, 6) + "..." + key.substring(key.length() - 4);
    }
}
