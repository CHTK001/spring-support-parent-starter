package com.chua.starter.ai.support.chat;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.chua.starter.account.channel.event.ChannelRemovedEvent;
import com.chua.starter.account.channel.service.AccountChannelModelService;
import com.chua.starter.ai.support.entity.SysAiGlobalSetting;
import com.chua.starter.ai.support.manage.service.OnnxProviderMaterializer;
import com.chua.starter.ai.support.mapper.SysAiGlobalSettingMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * 消费渠道删除快照，清理 AI 自有的默认模型引用与推理设备覆盖。
 *
 * <p>同步参与渠道删除事务，保留原先删除与默认模型清理同进同退的语义。
 * 路由缓存仍由 {@link ChannelCatalogChangeListener} 在事务提交后失效。</p>
 *
 * @author CH
 */
@Component
@RequiredArgsConstructor
public class ChannelRemovalListener {

    /** AI 全局设置持久层。 */
    private final SysAiGlobalSettingMapper globalSettingMapper;
    /** 通过渠道查询契约核实其他渠道是否仍提供同名模型。 */
    private final AccountChannelModelService accountChannelModelService;
    /** 本地推理设备同步。 */
    private final OnnxProviderMaterializer onnxProviderMaterializer;

    /**
     * 在删除事务内清理 AI 侧引用，异常继续传播给发布方以触发回滚。
     *
     * @param event 渠道删除快照
     */
    @EventListener
    public void onChannelRemoved(ChannelRemovedEvent event) {
        clearGlobalSettingsReferencing(event.providerId(), event.ownedModels());
        if (OnnxProviderMaterializer.ONNX_PROVIDER_ID.equalsIgnoreCase(event.providerId().trim())
                || event.platform() != null && event.platform().toLowerCase(Locale.ROOT).contains("onnx")) {
            onnxProviderMaterializer.syncProviderDevice(event.providerId());
        }
    }

    /**
     * 清理 AI 全局设置中的渠道限定模型名，以及已无其他渠道提供的裸模型名。
     *
     * @param providerId 被删除的渠道标识
     * @param ownedModels 删除前的模型名快照
     * @return 清理条数
     */
    private int clearGlobalSettingsReferencing(String providerId, List<String> ownedModels) {
        if (providerId == null || providerId.trim().isEmpty()) {
            return 0;
        }
        int cleared = 0;
        String prefix = providerId + ":";
        for (SysAiGlobalSetting setting : globalSettingMapper.selectList(
                new LambdaQueryWrapper<SysAiGlobalSetting>()
                        .likeRight(SysAiGlobalSetting::getValue, prefix))) {
            if (setting.getValue() != null && setting.getValue().startsWith(prefix)) {
                cleared += globalSettingMapper.update(null, new LambdaUpdateWrapper<SysAiGlobalSetting>()
                        .eq(SysAiGlobalSetting::getId, setting.getId())
                        .set(SysAiGlobalSetting::getValue, ""));
            }
        }
        // 裸模型名：仅当该模型名未被其它渠道占用时才可安全清空，避免误伤同名模型
        for (String model : ownedModels) {
            if (model == null || model.trim().isEmpty() || model.contains(":")) {
                continue;
            }
            if (accountChannelModelService.countByModel(model) > 0) {
                continue;
            }
            cleared += globalSettingMapper.update(null, new LambdaUpdateWrapper<SysAiGlobalSetting>()
                    .eq(SysAiGlobalSetting::getValue, model)
                    .set(SysAiGlobalSetting::getValue, ""));
        }
        return cleared;
    }
}
