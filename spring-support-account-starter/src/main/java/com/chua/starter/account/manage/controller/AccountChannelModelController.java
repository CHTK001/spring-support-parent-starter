package com.chua.starter.account.manage.controller;

import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.account.channel.service.AccountChannelModelManagementService;
import com.chua.starter.account.channel.service.AccountChannelPlatformAccess;
import com.chua.starter.account.channel.support.ChannelManagementException;
import com.chua.starter.account.common.ApiErrorCode;
import com.chua.starter.account.common.ApiResult;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 渠道模型管理接口，资产事务与变更通知统一交给账号模块业务。
 *
 * @author CH
 */
@ApiReturnFormatIgnore
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountChannelModelController {

    /** 模型管理事务。 */
    private final AccountChannelModelManagementService accountChannelModelManagementService;

    /**
     * 列出当前请求可见的渠道模型。
     *
     * @param providerId 可选渠道过滤
     * @param onnxKey 保留的本地推理平台请求头，不改变管理员可见性
     * @param webKey 浏览器推理平台密钥
     * @return 模型详情列表
     */
    @GetMapping("/provider-models")
    public ApiResult<List<Map<String, Object>>> listProviderModels(
            @RequestParam(value = "provider_id", required = false) String providerId,
            @RequestHeader(value = AccountChannelPlatformAccess.HEADER_ONNX_APP_KEY, required = false) String onnxKey,
            @RequestHeader(value = AccountChannelPlatformAccess.HEADER_WEB_APP_KEY, required = false) String webKey) {
        return ApiResult.ok(accountChannelModelManagementService.list(providerId, webKey));
    }

    /**
     * 保存模型资产及完整能力集。
     *
     * @param body 模型输入
     * @return 保存后的模型详情
     */
    @Permission("admin")
    @PutMapping("/provider-models")
    public ApiResult<Map<String, Object>> saveProviderModel(@RequestBody Map<String, Object> body) {
        return ApiResult.ok(accountChannelModelManagementService.save(body));
    }

    /**
     * 重命名模型复合标识。
     *
     * @param body 渠道、旧名称与新名称
     * @return 改名后的模型详情
     */
    @Permission("admin")
    @PostMapping("/provider-models/rename")
    public ApiResult<Map<String, Object>> renameProviderModel(@RequestBody Map<String, Object> body) {
        return ApiResult.ok(accountChannelModelManagementService.rename(body));
    }

    /**
     * 删除指定渠道下的单条模型。
     *
     * @param providerId 渠道标识
     * @param model 模型标识
     * @return 成功响应
     */
    @Permission("admin")
    @DeleteMapping("/provider-models")
    @Transactional(rollbackFor = Exception.class)
    public ApiResult<Void> deleteProviderModel(@RequestParam("provider_id") String providerId,
                                               @RequestParam("model") String model) {
        accountChannelModelManagementService.delete(providerId, model);
        return ApiResult.ok();
    }

    /**
     * 批量删除模型，响应包含实际删除条数。
     *
     * @param body 含模型复合标识 ids 的请求
     * @return 成功标识与实际删除条数
     */
    @Permission("admin")
    @DeleteMapping("/provider-models/batch")
    @Transactional(rollbackFor = Exception.class)
    public ApiResult<Map<String, Object>> batchDeleteProviderModels(@RequestBody Map<String, ?> body) {
        @SuppressWarnings("unchecked")
        List<String> ids = body == null ? null : (List<String>) body.get("ids");
        if (CollectionUtils.isEmpty(ids)) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "ids 不能为空");
        }
        int deleted = accountChannelModelManagementService.deleteBatch(ids);
        Map<String, Object> result = new HashMap<>(2);
        result.put("success", true);
        result.put("deletedCount", deleted);
        return ApiResult.ok(result);
    }
}
