package com.chua.starter.ai.support.chat;

import com.chua.starter.account.channel.event.ChannelModelRemovedEvent;
import com.chua.starter.account.channel.event.ChannelModelsRemovedEvent;
import com.chua.starter.account.channel.service.AccountChannelModelService;
import com.chua.starter.account.channel.service.AccountChannelService;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.ai.support.manage.service.OnnxProviderMaterializer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * 同步清理被删除模型的 AI 路由成员与本地推理设备覆盖。
 *
 * @author CH
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChannelModelRemovalListener {

    /** 渠道查询与路由组配置写入契约。 */
    private final AccountChannelService accountChannelService;
    /** AI 路由组规则。 */
    private final RouterGroupService routerGroupService;
    /** 路由组客户端缓存。 */
    private final ModelClientResolver modelClientResolver;
    /** 本地推理设备同步。 */
    private final OnnxProviderMaterializer onnxProviderMaterializer;

    /**
     * 单条删除后先清路由成员，再刷新删除前已定位的渠道。
     *
     * @param event 删除前的渠道与模型快照
     */
    @EventListener
    public void onModelRemoved(ChannelModelRemovedEvent event) {
        pruneRouterGroupMembers(event.providerId(), event.model());
        refreshOnnxDevice(event.providerId(), event.platform());
    }

    /**
     * 整批模型删除后按输入顺序清理，仅相邻同渠道合并设备刷新。
     *
     * @param event 保留次序与重复标识的删除通知
     */
    @EventListener
    public void onModelsRemoved(ChannelModelsRemovedEvent event) {
        String lastProviderId = null;
        for (AccountChannelModelService.ModelKey key : event.models()) {
            pruneRouterGroupMembers(key.providerId(), key.model());
            if (!key.providerId().equals(lastProviderId)) {
                SysAccountChannel provider = accountChannelService.require(key.providerId());
                refreshOnnxDevice(provider.getProviderId(), provider.getPlatform());
                lastProviderId = key.providerId();
            }
        }
    }

    /**
     * 模型行删除后，把它从所有路由组成员表里摘掉。
     *
     * @param providerId 被删模型所属渠道
     * @param model 被删模型
     */
    private void pruneRouterGroupMembers(String providerId, String model) {
        try {
            List<SysAccountChannel> all = accountChannelService.listAll().stream()
                    .filter(routerGroupService::isRouterGroup)
                    .toList();
            for (com.chua.starter.ai.support.chat.RouterGroupService.PrunedGroup pruned
                    : routerGroupService.pruneMemberDeletions(all, providerId, model)) {
                // 渠道行的写入仍走账号模块业务，AI 只提供「新的路由组配置」这份内容
                SysAccountChannel update = accountChannelService.require(pruned.providerId());
                update.setExtra(pruned.extra());
                accountChannelService.save(update, false, null);
                modelClientResolver.invalidateRouterGroup(pruned.providerId());
            }
        } catch (Exception e) {
            log.warn("清理路由组成员失败 {}:{}: {}", providerId, model, e.getMessage());
        }
    }

    /**
     * 对本地推理渠道刷新设备覆盖。
     *
     * @param providerId 渠道标识
     * @param platform 渠道平台
     */
    private void refreshOnnxDevice(String providerId, String platform) {
        if (OnnxProviderMaterializer.ONNX_PROVIDER_ID.equalsIgnoreCase(providerId == null ? "" : providerId.trim())
                || platform != null && platform.toLowerCase(Locale.ROOT).contains("onnx")) {
            onnxProviderMaterializer.syncProviderDevice(providerId);
        }
    }
}
