package com.chua.starter.account.manage.controller;

import com.chua.starter.account.channel.service.AccountChannelCatalogService;
import com.chua.starter.account.channel.service.AccountChannelConcurrencyService;
import com.chua.starter.account.channel.service.AccountChannelPlatformAccess;
import com.chua.starter.account.common.ApiResult;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 渠道目录查询入口，基础规则和查询顺序由账号模块统一维护。
 *
 * @author CH
 */
@ApiReturnFormatIgnore
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountChannelCatalogController {

    /** 渠道目录业务。 */
    private final AccountChannelCatalogService accountChannelCatalogService;
    /** Runtime provider budgets owned by account. */
    private final AccountChannelConcurrencyService accountChannelConcurrencyService;

    /** @return administrator-only process-local provider runtime state */
    @Permission("admin")
    @GetMapping("/providers/concurrency")
    public ApiResult<List<AccountChannelConcurrencyService.Status>> concurrency() {
        return ApiResult.ok(accountChannelConcurrencyService.statuses());
    }

    /** @param providerId provider @return administrator-only process-local provider runtime state */
    @Permission("admin")
    @GetMapping("/providers/{provider_id}/concurrency")
    public ApiResult<AccountChannelConcurrencyService.Status> concurrency(@PathVariable("provider_id") String providerId) {
        return ApiResult.ok(accountChannelConcurrencyService.status(providerId));
    }

    /**
     * 获取渠道凭据明文。
     * @param providerId 渠道标识
     * @return 完整凭据或空映射
     */
    @Permission("admin")
    @GetMapping("/providers/{provider_id}/credentials")
    public ApiResult<Map<String, Object>> getProviderCredentials(@PathVariable("provider_id") String providerId) {
        return ApiResult.ok(accountChannelCatalogService.credentials(providerId));
    }

    /**
     * 列出当前请求可见的渠道及模型。
     * @param enabledOnly 是否仅返回开启的渠道与模型
     * @param onnxKey 保留的请求头，本地推理目录仍仅管理员可见
     * @param webKey 浏览器推理平台密钥
     * @return 渠道目录
     */
    @GetMapping("/providers")
    public ApiResult<List<Map<String, Object>>> listProviders(
            @RequestParam(value = "enabled_only", required = false, defaultValue = "true") boolean enabledOnly,
            @RequestHeader(value = AccountChannelPlatformAccess.HEADER_ONNX_APP_KEY, required = false) String onnxKey,
            @RequestHeader(value = AccountChannelPlatformAccess.HEADER_WEB_APP_KEY, required = false) String webKey) {
        return ApiResult.ok(accountChannelCatalogService.list(enabledOnly, webKey));
    }

    /**
     * 获取渠道详情，保留全部模型与既有可见性语义。
     * @param providerId 渠道标识
     * @return 渠道详情
     */
    @GetMapping("/providers/{provider_id}")
    public ApiResult<Map<String, Object>> getProvider(@PathVariable("provider_id") String providerId) {
        return ApiResult.ok(accountChannelCatalogService.detail(providerId));
    }
}
