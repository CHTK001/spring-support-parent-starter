package com.chua.starter.ai.support.chat;

import com.chua.starter.account.channel.event.ChannelModelsImportedEvent;
import com.chua.starter.ai.support.manage.service.AiChannelRouteCacheInvalidator;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 模型导入完成后刷新 AI 自有路由缓存，失效时机由缓存服务绑定事务。 */
@Component
@RequiredArgsConstructor
public class ChannelModelImportListener {

    /** AI 自有路由缓存。 */
    private final AiChannelRouteCacheInvalidator routeCacheInvalidator;

    /**
     * 保留包括空导入在内的提交后失效行为。
     * @param event 已完成的导入命令
     */
    @EventListener
    public void onModelsImported(ChannelModelsImportedEvent event) {
        routeCacheInvalidator.invalidateRouteCache("provider-models-imported");
    }
}
