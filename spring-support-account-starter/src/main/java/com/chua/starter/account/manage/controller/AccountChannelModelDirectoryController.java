package com.chua.starter.account.manage.controller;

import com.chua.starter.account.channel.service.AccountChannelModelCatalogService;
import com.chua.starter.account.channel.support.ChannelManagementException;
import com.chua.starter.account.common.ApiErrorCode;
import com.chua.starter.account.common.ApiResult;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/** 渠道模型目录的管理入口。 */
@ApiReturnFormatIgnore
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountChannelModelDirectoryController {

    /** 目录校验与投影。 */
    private final AccountChannelModelCatalogService catalog;

    /** 拉取已保存渠道的模型目录。 */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/models")
    public ApiResult<Map<String, Object>> fetch(@PathVariable("provider_id") String providerId,
                                               @RequestBody(required = false) Map<String, Object> body) {
        return ApiResult.ok(catalog.fetch(providerId, body));
    }

    /** 创建前使用请求中的地址和凭据预览目录。 */
    @Permission("admin")
    @PostMapping("/providers/fetch-models")
    public ApiResult<Map<String, Object>> preview(@RequestBody Map<String, Object> body) {
        return ApiResult.ok(catalog.preview(body));
    }

    /** 认证、权限和限流保留业务错误；其他目录读取失败沿用空列表提示。 */
    @Permission("admin")
    @GetMapping("/providers/{provider_id}/remote_models")
    public ApiResult<?> remote(@PathVariable("provider_id") String providerId) {
        try {
            return ApiResult.ok(catalog.remote(providerId));
        } catch (ChannelManagementException ex) {
            ApiErrorCode code = ex.getErrorCode();
            if (code == ApiErrorCode.UNAUTHORIZED || code == ApiErrorCode.FORBIDDEN
                    || code == ApiErrorCode.RATE_LIMITED) {
                return ApiResult.error(code.getCode(), ex.getMessage());
            }
            Map<String, Object> empty = new LinkedHashMap<>(4);
            empty.put("models", new ArrayList<>());
            empty.put("items", new ArrayList<>());
            empty.put("hint", "未能从供应商获取模型列表，请检查 API 地址与网络连接");
            return ApiResult.ok(empty);
        }
    }
}
