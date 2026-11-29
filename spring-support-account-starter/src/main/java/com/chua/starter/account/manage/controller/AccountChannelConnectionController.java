package com.chua.starter.account.manage.controller;

import com.chua.starter.account.channel.service.AccountChannelConnectionService;
import com.chua.starter.account.channel.service.AccountChannelService;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelConnection;
import com.chua.starter.account.channel.support.ChannelManagementException;
import com.chua.starter.account.common.ApiErrorCode;
import com.chua.starter.account.common.ApiResult;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.common.support.api.annotations.ApiReturnFormatIgnore;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 渠道连接管理入口，复用账号模块的归属隔离、凭据更新与变更事件。
 *
 * @author CH
 */
@ApiReturnFormatIgnore
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AccountChannelConnectionController {

    /** 渠道定位与可见性规则。 */
    private final AccountChannelService accountChannelService;
    /** 连接凭据与归属业务。 */
    private final AccountChannelConnectionService accountChannelConnectionService;

    /**
     * 列举当前账号可见的渠道连接。
     *
     * @param providerId 渠道标识
     * @return 不含凭据明文的连接列表
     */
    @GetMapping("/providers/{provider_id}/connections")
    public ApiResult<List<Map<String, Object>>> listConnections(@PathVariable("provider_id") String providerId) {
        accountChannelService.requireVisible(providerId);
        List<SysAccountChannelConnection> conns = accountChannelService.connectionsOf(providerId);
        List<Map<String, Object>> items = conns.stream()
                .map(this::toConnectionResponse)
                .collect(Collectors.toList());
        return ApiResult.ok(items);
    }

    /**
     * 获取当前账号在指定角色下优先使用的连接。
     *
     * @param providerId 渠道标识
     * @param role 连接角色
     * @return 不含凭据明文的连接详情
     */
    @GetMapping("/providers/{provider_id}/connections/{role}")
    public ApiResult<Map<String, Object>> getConnection(@PathVariable("provider_id") String providerId,
                                                        @PathVariable("role") String role) {
        accountChannelService.requireVisible(providerId);
        // 账号隔离与「自己名下优先」的取值规则由账号模块的连接业务负责
        return ApiResult.ok(toConnectionResponse(accountChannelConnectionService.require(providerId, role)));
    }

    /**
     * 保存连接，未传入的凭据保留原值。
     *
     * @param providerId 渠道标识
     * @param body 连接输入
     * @return 不含凭据明文的连接详情
     */
    @Permission("admin")
    @PutMapping("/providers/{provider_id}/connections")
    @Transactional(rollbackFor = Exception.class)
    public ApiResult<Map<String, Object>> saveConnection(@PathVariable("provider_id") String providerId,
                                                         @RequestBody Map<String, Object> body) {
        SysAccountChannel entity = accountChannelService.require(providerId);
        requireStr(body, "role");
        // 新建必填凭证、更新只覆盖显式字段、归属隔离与事件广播都在账号模块的连接业务里
        return ApiResult.ok(toConnectionResponse(accountChannelConnectionService.save(providerId, body)));
    }

    /**
     * 删除当前账号可见的同角色连接。
     *
     * @param providerId 渠道标识
     * @param role 连接角色
     * @return 成功响应
     */
    @Permission("admin")
    @DeleteMapping("/providers/{provider_id}/connections/{role}")
    @Transactional(rollbackFor = Exception.class)
    public ApiResult<Void> deleteConnection(@PathVariable("provider_id") String providerId,
                                            @PathVariable("role") String role) {
        accountChannelService.require(providerId);
        // 只删自己名下的连接，别人的同 role 行不会被这条请求带走
        accountChannelConnectionService.delete(providerId, role);
        return ApiResult.ok();
    }

    /**
     * 构造连接响应，只回显凭据是否存在。
     *
     * @param conn 连接实体
     * @return 连接响应
     */
    private Map<String, Object> toConnectionResponse(SysAccountChannelConnection conn) {
        Map<String, Object> map = new LinkedHashMap<>(10);
        map.put("connection_id", conn.getConnectionId());
        map.put("provider_id", conn.getProviderId());
        map.put("role", conn.getRole());
        if (conn.getLabel() != null) {
            map.put("label", conn.getLabel());
        }
        map.put("base_url", conn.getBaseUrl());
        map.put("auth_scheme", conn.getAuthScheme());
        map.put("has_credentials", conn.getCredentials() != null && !conn.getCredentials().isEmpty());
        map.put("extra", conn.getExtra());
        map.put("created_at", conn.getCreatedAt());
        map.put("updated_at", conn.getUpdatedAt());
        return map;
    }

    /**
     * 校验必填文本，沿用管理入口的空白判断与错误信息。
     *
     * @param map 请求输入
     * @param key 字段名
     * @return 非空文本
     */
    private String requireStr(Map<String, Object> map, String key) {
        Object value = map.get(key);
        String text = value == null ? null : String.valueOf(value);
        if (text == null || text.isBlank()) {
            throw new ChannelManagementException(ApiErrorCode.INVALID_PARAM, "字段 " + key + " 不能为空");
        }
        return text;
    }
}
