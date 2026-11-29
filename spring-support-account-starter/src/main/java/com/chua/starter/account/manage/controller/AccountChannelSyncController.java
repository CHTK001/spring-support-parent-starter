package com.chua.starter.account.manage.controller;

import com.chua.starter.account.channel.service.AccountChannelSyncService;
import com.chua.starter.account.common.ApiResult;
import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import com.chua.starter.common.support.annotations.Permission;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 渠道同步提交与状态查询，URL 与响应契约保持不变。 */
@ApiReturnFormatIgnore
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountChannelSyncController {

    /** 同步规则、事务与任务编排。 */
    private final AccountChannelSyncService syncService;

    /**
     * 提交目录、限制、描述及宿主分节同步。
     * @param providerId 渠道标识
     * @param body 可选的 try_fix 与 overwrite_descriptions
     * @return 任务标识与提交状态
     */
    @Permission("admin")
    @PostMapping("/providers/{provider_id}/sync")
    public ApiResult<Map<String, Object>> syncProvider(@PathVariable("provider_id") String providerId,
                                                     @RequestBody(required = false) Map<String, Object> body) {
        return ApiResult.ok(syncService.submit(providerId, body));
    }

    /**
     * 查询进程内同步任务。
     * @param taskId 任务标识
     * @return 状态、时间及结果或错误
     */
    @Permission("admin")
    @GetMapping("/provider-sync-tasks/{task_id}")
    public ApiResult<Map<String, Object>> providerSyncTask(@PathVariable("task_id") String taskId) {
        return ApiResult.ok(syncService.task(taskId));
    }
}
