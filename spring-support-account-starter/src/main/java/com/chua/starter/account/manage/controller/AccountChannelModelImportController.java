package com.chua.starter.account.manage.controller;

import com.chua.starter.account.channel.service.AccountChannelModelImportService;
import com.chua.starter.account.common.ApiResult;
import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import com.chua.starter.common.support.annotations.Permission;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 渠道模型批量导入入口，业务与事务均由账号模块完成。 */
@ApiReturnFormatIgnore
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountChannelModelImportController {

    /** 模型导入命令。 */
    private final AccountChannelModelImportService imports;

    /**
     * 从渠道目录导入全部或选中的模型。
     * @param providerId 渠道标识
     * @param body 可选的地址修正与模型选择
     * @return 导入计数及模型详情
     */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/models/import-all")
    public ApiResult<Map<String, Object>> importAll(@PathVariable("provider_id") String providerId,
                                                  @RequestBody(required = false) Map<String, Object> body) {
        return ApiResult.ok(imports.importAll(providerId, body));
    }
}
