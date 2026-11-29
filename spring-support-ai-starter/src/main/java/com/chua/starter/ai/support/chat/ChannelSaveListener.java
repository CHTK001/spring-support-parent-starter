package com.chua.starter.ai.support.chat;

import com.chua.starter.account.channel.event.ChannelSavedEvent;
import com.chua.starter.account.channel.support.AccountChannelPlatforms;
import com.chua.starter.ai.support.manage.service.OnnxProviderMaterializer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 渠道写入后同步 AI 自有的模型镜像与推理设备，保留原入口的异常边界。
 * @author CH
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChannelSaveListener {

    /** 本地模型镜像及推理设备同步。 */
    private final OnnxProviderMaterializer onnxProviderMaterializer;

    /**
     * 创建时同步失败只记录警告；编辑时失败继续向原事务传播。
     * @param event 已写入的渠道标识、平台和操作
     */
    @EventListener
    public void onChannelSaved(ChannelSavedEvent event) {
        if (!AccountChannelPlatforms.isOnnxProvider(event.providerId())
                && !AccountChannelPlatforms.isOnnxPlatform(event.platform())) {
            return;
        }
        if (event.operation() == ChannelSavedEvent.Operation.CREATED) {
            try {
                onnxProviderMaterializer.syncModels(event.providerId());
                onnxProviderMaterializer.syncProviderDevice(event.providerId());
            } catch (Exception e) {
                log.warn("[OnnxProvider] 新增后同步模型失败（不影响供应商行）: {}", e.getMessage());
            }
        } else {
            onnxProviderMaterializer.syncProviderDevice(event.providerId());
        }
    }
}
