package com.chua.starter.ai.support.chat;

import com.chua.starter.account.channel.event.ChannelModelSavedEvent;
import com.chua.starter.ai.support.manage.service.AiChannelModelViewContributor;
import com.chua.starter.ai.support.manage.service.AiChannelRouteCacheInvalidator;
import com.chua.starter.ai.support.manage.service.OnnxProviderMaterializer;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 模型资产写入后，只处理 AI 自有的 ONNX 与路由缓存副作用。 */
@Component
@RequiredArgsConstructor
public class ChannelModelSaveListener {

    /** ONNX 运行时设备覆盖。 */
    private final OnnxProviderMaterializer onnxProviderMaterializer;
    /** 保留提交后失效时机的路由缓存服务。 */
    private final AiChannelRouteCacheInvalidator routeCacheInvalidator;

    /**
     * 同步完成运行时刷新；失败时继续传播至账号资产事务。
     *
     * @param event 已完成的资产写入
     */
    @EventListener
    public void onModelSaved(ChannelModelSavedEvent event) {
        if (AiChannelModelViewContributor.isOnnxProvider(event.providerId())
                || AiChannelModelViewContributor.isOnnxPlatform(event.platform())) {
            onnxProviderMaterializer.syncProviderDevice(event.providerId());
        }
        switch (event.operation()) {
            case CREATED -> routeCacheInvalidator.invalidateRouteCache("provider-model-created");
            case UPDATED -> routeCacheInvalidator.invalidateRouteCache("provider-model-updated");
            case RENAMED -> {
            }
        }
    }
}
