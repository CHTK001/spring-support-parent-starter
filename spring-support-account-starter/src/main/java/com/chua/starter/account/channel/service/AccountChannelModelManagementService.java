package com.chua.starter.account.channel.service;

import com.chua.starter.account.channel.event.ChannelModelRemovedEvent;
import com.chua.starter.account.channel.event.ChannelModelsRemovedEvent;
import com.chua.starter.account.channel.event.ChannelModelSavedEvent;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import com.chua.starter.account.channel.support.AccountChannelModelInput;
import com.chua.starter.account.channel.support.AccountChannelManagementIdentity;
import com.chua.starter.account.channel.support.AccountChannelPlatforms;
import com.chua.starter.account.channel.support.ChannelManagementException;
import com.chua.starter.account.channel.view.AccountChannelModelView;
import com.chua.starter.account.common.ApiErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 渠道模型目录查询、管理命令及引用变更通知的事务边界。
 *
 * <p>账号模块完成模型资产写入，再同步通知消费方处理其自有引用。
 * 同步消费失败继续传播，保留写入与引用清理同进同退的语义。</p>
 *
 * @author CH
 */
@Service
@RequiredArgsConstructor
public class AccountChannelModelManagementService {

    /** 渠道定位。 */
    private final AccountChannelService accountChannelService;
    /** 模型资产业务。 */
    private final AccountChannelModelService accountChannelModelService;
    /** 事务内的领域通知。 */
    private final ApplicationEventPublisher events;
    /** 可选的模型元数据补全，不选择消费方实现。 */
    private final ObjectProvider<AccountChannelModelMetadataContributor> metadataContributors;
    /** 模型资产响应及消费方展示扩展。 */
    private final AccountChannelModelView modelView;
    /** 宿主提供的平台密钥门禁，不选择配置实现。 */
    private final ObjectProvider<AccountChannelPlatformAccess> platformAccess;
    /** 管理入口的宿主身份读取。 */
    private final AccountChannelManagementIdentity managementIdentity;

    /**
     * 按可见性列出模型，保留先读取资产、再校验平台门禁的顺序。
     *
     * @param provider_id 可选渠道过滤
     * @param webKey 浏览器推理平台密钥
     * @return 当前请求可见的模型详情
     */
    public List<Map<String, Object>> list(String provider_id, String webKey) {
        List<SysAccountChannelModel> models = accountChannelModelService.listAll(provider_id);
        // ONNX 供应商（用户自己添加、仅管理员可见）的模型同样不外泄
        boolean admin = managementIdentity.isAdmin();
        // Web 平台密钥门禁：配置了 web_app_key 后，非管理员必须携带匹配密钥才能拿到 Web 模型
        boolean webVisible = admin || verifyPlatformAccess(AccountChannelPlatformAccess.PLATFORM_WEB, webKey);
        List<Map<String, Object>> items = new ArrayList<>(8); // 模型数量不可预估
        for (SysAccountChannelModel model : models) {
            SysAccountChannel provider = accountChannelService.find(model.getProviderId());
            if (provider != null) {
                if (!admin && AccountChannelPlatforms.isOnnxRow(provider)) {
                    continue;
                }
                if (!webVisible && AccountChannelPlatforms.isWebRow(provider)) {
                    continue;
                }
                items.add(modelView.toResponse(provider, model));
            }
        }
        return items;
    }

    /** 未安装门禁等同于未配置密钥，已安装时各实现均须放行。 */
    private boolean verifyPlatformAccess(String platform, String key) {
        return platformAccess.orderedStream().allMatch(access -> access.verify(platform, key));
    }

    /**
     * 保存模型资产，按新增或编辑分支完成补全、写入、通知及响应。
     *
     * @param body 完整模型输入
     * @return 保存后的模型详情
     */
    @Transactional(rollbackFor = Exception.class)
    @SuppressWarnings("unchecked")
    public Map<String, Object> save(Map<String, Object> body) {
        String providerId = requireStr(body, "provider_id");
        SysAccountChannel provider = accountChannelService.require(providerId);
        Map<String, Object> modelInput = (Map<String, Object>) body.get("model");
        if (modelInput == null) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "model 不能为空");
        }
        String modelName = requireStr(modelInput, "model");

        SysAccountChannelModel existing = accountChannelModelService.find(providerId, modelName);

        if (existing == null) {
            SysAccountChannelModel newModel = AccountChannelModelInput.toModelEntity(providerId, modelInput, System.currentTimeMillis(), requireStr(modelInput, "model"));
            // 仅新增分支补全尚未配置的指标字段。
            enrichFromMetrics(provider, newModel);
            accountChannelModelService.create(newModel);
            notifyModelSaved(provider, ChannelModelSavedEvent.Operation.CREATED);
            return modelView.toResponse(provider, newModel);
        } else {
            AccountChannelModelInput.applyModelInput(existing, modelInput);
            accountChannelModelService.saveEdited(existing);
            notifyModelSaved(provider, ChannelModelSavedEvent.Operation.UPDATED);
            return modelView.toResponse(provider, existing);
        }
    }

    /**
     * 原子改名后按需补全新标识的元数据，再同步通知运行时引用消费方。
     *
     * @param body 渠道、旧名称与新名称
     * @return 改名后的模型详情
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> rename(Map<String, Object> body) {
        String providerId = requireStr(body, "provider_id");
        SysAccountChannel provider = accountChannelService.require(providerId);
        String oldName = requireStr(body, "model");
        String newName = requireStr(body, "new_model");
        SysAccountChannelModel existing = accountChannelModelService.find(providerId, oldName);
        if (existing == null) {
            throw new ChannelManagementException(ApiErrorCode.NOT_FOUND, "provider model 不存在: " + oldName);
        }
        SysAccountChannelModel renamed = accountChannelModelService.rename(providerId, oldName, newName);
        if (enrichFromMetrics(provider, renamed)) {
            accountChannelModelService.updateByKey(renamed);
        }
        notifyModelSaved(provider, ChannelModelSavedEvent.Operation.RENAMED);
        return modelView.toResponse(provider, renamed);
    }

    /** 先让全部元数据扩展补全，再由当前命令决定是否持久化。 */
    private boolean enrichFromMetrics(SysAccountChannel provider, SysAccountChannelModel model) {
        boolean changed = false;
        for (AccountChannelModelMetadataContributor contributor : metadataContributors.orderedStream().toList()) {
            changed |= contributor.enrichFromMetrics(provider, model);
        }
        return changed;
    }

    /** 同步通知，异常继续传播以保留事务回滚语义。 */
    private void notifyModelSaved(SysAccountChannel provider, ChannelModelSavedEvent.Operation operation) {
        events.publishEvent(new ChannelModelSavedEvent(provider.getProviderId(), provider.getPlatform(), operation));
    }

    /** 使用资产输入映射的同一字符串转换，并保留既有必填错误。 */
    private String requireStr(Map<String, Object> map, String key) {
        String s = AccountChannelModelInput.str(map, key);
        if (s == null) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "字段 " + key + " 不能为空");
        }
        return s;
    }

    /**
     * 删除单条模型，保留先定位渠道、再删除模型、最后清理引用的顺序。
     *
     * @param providerId 渠道标识
     * @param model 模型标识
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(String providerId, String model) {
        SysAccountChannel provider = accountChannelService.require(providerId);
        accountChannelModelService.delete(providerId, model);
        events.publishEvent(new ChannelModelRemovedEvent(providerId, provider.getPlatform(), model));
    }

    /**
     * 完成整批模型删除后，按原输入顺序同步通知引用清理。
     *
     * <p>底层命令先完成整批格式校验与写入；通知序列仍包含有效但未命中行的标识，
     * 与管理端原先对这些标识执行引用清理的行为一致。</p>
     *
     * @param ids 模型复合标识
     * @return 实际删除条数
     */
    @Transactional(rollbackFor = Exception.class)
    public int deleteBatch(List<String> ids) {
        int deleted = accountChannelModelService.deleteBatch(ids);
        List<AccountChannelModelService.ModelKey> keys = new ArrayList<>(ids.size());
        for (String id : ids) {
            AccountChannelModelService.ModelKey key = AccountChannelModelService.ModelKey.parse(id);
            if (key != null) {
                keys.add(key);
            }
        }
        events.publishEvent(new ChannelModelsRemovedEvent(keys));
        return deleted;
    }
}
