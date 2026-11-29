package com.chua.starter.ai.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.ai.support.chat.DecisionClientRegistry;
import com.chua.starter.ai.support.service.SysAiGlobalSettingService;
import com.chua.starter.common.support.annotations.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.List;
import java.util.Map;

/**
 * 决策供应商清单端点。
 *
 * <p>供会话配置的「决策模型」下拉使用：列出已启用且平台属于决策协议
 * （System one / decisions）的供应商。选择结果写入
 * {@code session.decision_provider_id} 的全局默认或用户覆盖，
 * 流式编排准备阶段读出并挂到 Agent 上（见 {@code DecisionClientRegistry}）。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
@RestController
@RequestMapping("/v2/decision-providers")
@Tag(name = "AI 决策供应商")
@RequiredArgsConstructor
public class DecisionProviderController {

    /**
     * 决策能力入口：读取当前渠道配置并装配独立客户端
     */
    private final DecisionClientRegistry decisionClientRegistry;

    /** 决策默认值沿用统一全局配置服务及热更新事件。 */
    private final SysAiGlobalSettingService globalSettingService;

    /**
     * 读取全局默认决策模型，不混入当前用户覆盖。
     *
     * @return 全局供应商标识
     */
    @GetMapping("/settings/global")
    @Permission("admin")
    public ReturnResult<Map<String, String>> globalSettings() {
        return ReturnResult.ok(Map.of("decision_provider_id",
                globalSettingService.getValue("session", "decision_provider_id").orElse("")));
    }

    /**
     * 保存全局默认决策模型，管理员之外不能写全局层。
     *
     * @param settings 决策供应商标识，空串表示不使用
     * @return 保存后的全局默认值
     */
    @PutMapping("/settings/global")
    @Permission("admin")
    public ReturnResult<Map<String, String>> updateGlobalSettings(@RequestBody Map<String, String> settings) {
        String selected = settings.getOrDefault("decision_provider_id", "");
        selected = selected == null ? "" : selected.trim();
        final String providerId = selected;
        if (!providerId.isEmpty() && decisionClientRegistry.candidates().stream()
                .noneMatch(row -> providerId.equals(row.get("provider_id")))) {
            throw new com.chua.starter.ai.support.manage.common.ApiException(
                    com.chua.starter.ai.support.manage.common.ApiErrorCode.INVALID_PARAM, "请选择已启用的决策供应商");
        }
        globalSettingService.upsertValue("session", "decision_provider_id", providerId, null);
        return globalSettings();
    }

    /**
     * 可选的决策供应商清单（启用 + 平台匹配）。
     *
     * @return 每行 provider_id / name / platform / model
     */
    @GetMapping
    @Operation(summary = "可选决策供应商清单")
    public ReturnResult<List<Map<String, Object>>> candidates() {
        return ReturnResult.ok(decisionClientRegistry.candidates());
    }
}
