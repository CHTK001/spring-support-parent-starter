package com.chua.starter.account.channel.service;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelConnection;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.account.channel.support.AccountChannelManagementIdentity;
import com.chua.starter.account.channel.support.AccountChannelPlatforms;
import com.chua.starter.account.channel.view.AccountChannelCatalogContributor;
import com.chua.starter.account.channel.view.AccountChannelView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 渠道目录、详情和凭据的基础查询及可见性编排。
 *
 * @author CH
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountChannelCatalogService {

    /** 渠道资产定位与排序查询。 */
    private final AccountChannelService accountChannelService;
    /** 渠道模型资产查询。 */
    private final AccountChannelModelService accountChannelModelService;
    /** 保留账号隔离的连接查询。 */
    private final AccountChannelConnectionService accountChannelConnectionService;
    /** 渠道基础投影与可选运行时字段。 */
    private final AccountChannelView accountChannelView;
    /** 沿用管理宿主的管理员口径。 */
    private final AccountChannelManagementIdentity managementIdentity;
    /** 由宿主按需提供的平台访问校验。 */
    private final ObjectProvider<AccountChannelPlatformAccess> platformAccess;
    /** 只作用于列表的消费方展示扩展。 */
    private final ObjectProvider<AccountChannelCatalogContributor> catalogContributors;

    /**
     * 获取完整凭据，权限由管理入口约束。
     * @param providerId 渠道标识
     * @return 凭据映射，未配置时为空映射
     */
    public Map<String, Object> credentials(String providerId) {
        SysAccountChannel entity = accountChannelService.require(providerId);
        Map<String, Object> credentials = entity.getCredentials();
        return credentials == null ? new LinkedHashMap<>() : credentials;
    }

    /**
     * 按原有次序校验身份与平台门禁，再查询、过滤并投影目录。
     * @param enabledOnly 是否仅返回开启的渠道及模型
     * @param webKey 浏览器推理平台密钥
     * @return 当前请求可见的渠道目录
     */
    public List<Map<String, Object>> list(boolean enabledOnly, String webKey) {
        boolean admin = managementIdentity.isAdmin();
        boolean webVisible = admin || platformAccess.orderedStream()
                .allMatch(access -> access.verify(AccountChannelPlatformAccess.PLATFORM_WEB, webKey));
        if (!webVisible) {
            log.info("[Providers] 非管理员未携带有效 Web 平台密钥，隐藏 Web 模型目录");
        }
        List<SysAccountChannel> providers = enabledOnly
                ? accountChannelService.listEnabled() : accountChannelService.listAll();
        List<Map<String, Object>> items = new ArrayList<>(8);
        for (SysAccountChannel provider : providers) {
            if (AccountChannelPlatforms.isOnnxRow(provider) && !admin) {
                continue;
            }
            if (AccountChannelPlatforms.isWebRow(provider) && !webVisible) {
                continue;
            }
            if (AccountChannelPlatforms.isOAuthChannelRow(provider) && !AccountChannelPlatforms.isFreeChannelRow(provider)) {
                continue;
            }
            List<SysAccountChannelModel> models = enabledOnly
                    ? accountChannelModelService.listEnabled(provider.getProviderId())
                    : accountChannelModelService.listAll(provider.getProviderId());
            // 基础响应当前不输出连接，仍保留既有查询与账号隔离顺序。
            List<SysAccountChannelConnection> connections = accountChannelConnectionService.list(provider.getProviderId());
            Map<String, Object> item = accountChannelView.toResponse(provider, models, connections);
            catalogContributors.orderedStream().forEach(contributor -> contributor.contributeItem(provider, item));
            items.add(item);
        }
        catalogContributors.orderedStream().forEach(contributor -> contributor.contributeCatalog(items));
        return items;
    }

    /**
     * 查询单条渠道详情，仅保留既有本地推理可见性约束。
     * @param providerId 渠道标识
     * @return 包含全部模型的渠道详情
     */
    public Map<String, Object> detail(String providerId) {
        SysAccountChannel entity = accountChannelService.requireVisible(providerId);
        List<SysAccountChannelModel> models = accountChannelModelService.listAll(providerId);
        List<SysAccountChannelConnection> connections = accountChannelConnectionService.list(providerId);
        return accountChannelView.toResponse(entity, models, connections);
    }
}
