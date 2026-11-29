package com.chua.starter.account.manage.controller;

import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.account.channel.service.AccountChannelService;
import com.chua.starter.account.channel.service.AccountChannelManagementService;
import com.chua.starter.account.channel.support.ChannelManagementException;
import com.chua.starter.account.common.ApiErrorCode;
import com.chua.starter.account.common.ApiResult;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 渠道生命周期管理入口，业务规则与级联统一由账号模块执行。
 *
 * @author CH
 */
@ApiReturnFormatIgnore
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountChannelManagementController {

    /** 渠道生命周期业务。 */
    private final AccountChannelService accountChannelService;

    /** 创建、编辑及克隆的完整管理事务。 */
    private final AccountChannelManagementService managementService;

    /**
     * 创建渠道及可选的初始模型、连接。
     * @param body 创建输入
     * @return 完整渠道响应
     */
    @Permission("admin")
    @PostMapping("/providers")
    public ApiResult<Map<String, Object>> createProvider(@RequestBody Map<String, Object> body) {
        return ApiResult.ok(managementService.create(body));
    }

    /**
     * 编辑渠道，缺省凭证保留。
     * @param providerId 渠道标识
     * @param body 更新输入
     * @return 完整渠道响应
     */
    @Permission("admin")
    @PutMapping("/providers/{provider_id}")
    public ApiResult<Map<String, Object>> updateProvider(@PathVariable("provider_id") String providerId,
                                                        @RequestBody Map<String, Object> body) {
        return ApiResult.ok(managementService.update(providerId, body));
    }

    /**
     * 克隆渠道及当前账号可见的连接。
     * @param providerId 源渠道标识
     * @param body 可选名称
     * @return 副本响应
     */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/clone")
    public ApiResult<Map<String, Object>> cloneProvider(@PathVariable("provider_id") String providerId,
                                                       @RequestBody(required = false) Map<String, Object> body) {
        return ApiResult.ok(managementService.clone(providerId, body));
    }

    /**
     * 删除单个渠道；渠道不存在时返回原有的不存在错误。
     *
     * @param providerId 渠道标识
     * @return 成功响应
     */
    @Permission("admin")
    @DeleteMapping("/providers/{provider_id}")
    @Transactional(rollbackFor = Exception.class)
    public ApiResult<Void> deleteProvider(@PathVariable("provider_id") String providerId) {
        accountChannelService.delete(List.of(providerId));
        return ApiResult.ok();
    }

    /**
     * 批量删除渠道，跳过已经不存在的渠道。
     *
     * @param body 含渠道标识数组 ids 的请求体
     * @return 成功标识与实际删除条数
     */
    @Permission("admin")
    @DeleteMapping("/providers/batch")
    @Transactional(rollbackFor = Exception.class)
    public ApiResult<Map<String, Object>> batchDeleteProviders(@RequestBody Map<String, ?> body) {
        List<String> ids = parseBatchProviderIds(body);
        int deleted = accountChannelService.deleteExisting(ids);
        Map<String, Object> result = new HashMap<>(2);
        result.put("success", true);
        result.put("deletedCount", deleted);
        return ApiResult.ok(result);
    }

    /**
     * 解析并整批校验标识，存在性由渠道业务按批量删除语义处理。
     *
     * @param body 含渠道标识数组 ids 的请求体
     * @return 已校验的标识列表
     */
    private List<String> parseBatchProviderIds(Map<String, ?> body) {
        @SuppressWarnings("unchecked")
        List<String> ids = body == null ? null : (List<String>) body.get("ids");
        if (CollectionUtils.isEmpty(ids)) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "ids 不能为空");
        }
        for (String id : ids) {
            if (id == null || id.isBlank()) {
                throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "id 不能为空");
            }
        }
        return ids;
    }
}
