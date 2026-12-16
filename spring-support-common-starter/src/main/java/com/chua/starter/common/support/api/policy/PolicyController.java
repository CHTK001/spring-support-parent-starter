package com.chua.starter.common.support.api.policy;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.common.support.annotations.SysLog;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 统一策略中心管理端点（{@code /v2/policy-center/**}）。
 *
 * <p>与 system 既有 {@code /v2/policy/**}（限流/黑白名单业务）并行：本端点只管
 * 策略中心的配置台账与热更新回执，业务规则仍在各自模块。读端点任意登录用户可读，
 * 写端点要求 {@code admin}（与全局 {@code @Permission} 口径一致；
 * 宿主未装配权限拦截时按登录态放行）。</p>
 *
 * <p>密钥类键（{@code CodecRequestKey} 等）回显一律掩码，保存后只回
 * {@code applied/requiresRestart} 与模块名，不回显原文。</p>
 */
@Tag(name = "统一策略中心")
@RestController
@RequestMapping("/v2/policy-center")
@RequiredArgsConstructor
public class PolicyController {

    /**
     * 密钥类键名（回显掩码）。
     */
    private static final List<String> SECRET_KEYS = List.of("CodecRequestKey", "codecRequestKey",
            "secret", "apiKey", "secretKey", "botSniffSecretKey");

    /**
     * 策略中心。
     */
    private final PolicyCenter center;

    /**
     * 策略存储（台账展示）。
     */
    private final PolicyStore store;

    /**
     * 模块台账列表。
     *
     * @return 模块列表（含键名与当前配置）
     */
    @Operation(summary = "策略模块列表")
    @GetMapping("/modules")
    public ReturnResult<List<Map<String, Object>>> modules() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (PolicyModule module : center.modules().values()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", module.name());
            row.put("displayName", module.displayName());
            row.put("keys", module.keys());
            // 键的渲染元数据（类型/范围/说明/是否热更），前端据此出控件；空表时前端走老口径兜底
            row.put("keyMetas", module.keyMetas());
            row.put("config", maskSecrets(center.config(module.name())));
            result.add(row);
        }
        return ReturnResult.ok(result);
    }

    /**
     * 模块完整配置（密钥掩码）。
     *
     * @param module 模块键
     * @return 配置映射
     */
    @Operation(summary = "模块配置")
    @GetMapping("/modules/{module}")
    public ReturnResult<Map<String, Object>> moduleConfig(@PathVariable String module) {
        return ReturnResult.ok(maskSecrets(center.config(module)));
    }

    /**
     * 全部策略行（台账）。
     *
     * @return 策略行列表
     */
    @Operation(summary = "策略行台账")
    @GetMapping("/rows")
    public ReturnResult<List<Map<String, Object>>> rows() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (PolicyRow row : store.listAll()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("module", row.getModule());
            view.put("configKey", row.getConfigKey());
            view.put("configValue", isSecret(row.getConfigKey()) ? "******" : row.getConfigValue());
            view.put("valueType", row.getValueType());
            view.put("description", row.getDescription());
            view.put("enabled", row.getEnabled());
            view.put("updatedAt", row.getUpdatedAt());
            result.add(view);
        }
        return ReturnResult.ok(result);
    }

    /**
     * 保存单键并热更新。
     *
     * @param body 请求体：{module, key, value, valueType?, description?}
     * @return 应用结果（含 applied / requiresRestart / message）
     */
    @Operation(summary = "保存策略并热更新")
    @PostMapping("/save")
    @SysLog
    @Permission(role = {"admin", "super_admin"})
    public ReturnResult<Map<String, Object>> save(@RequestBody Map<String, Object> body,
                                                  jakarta.servlet.http.HttpServletRequest request) {
        String module = stringOf(body.get("module"));
        String key = stringOf(body.get("key"));
        if (module.isBlank() || key.isBlank()) {
            return ReturnResult.error("module 与 key 不能为空");
        }
        String traceId = PolicyTraceContext.current(request);
        PolicyTraceContext.bind(traceId);
        try {
            PolicyApplyResult result = center.save(module, key, body.get("value"),
                    stringOf(body.get("valueType")), stringOf(body.get("description")));
            Map<String, Object> view = applyView(module, result, key);
            view.put("traceId", traceId);
            return ReturnResult.ok(view);
        } finally {
            PolicyTraceContext.unbind();
        }
    }

    /**
     * 保存前校验（只校验、不落盘）：前端在真正保存前先调本端点预检。
     *
     * @param body 请求体：{module, key, value} 或 {module, config:{键→值}}
     * @return 校验结果（valid / message）
     */
    @Operation(summary = "策略保存前校验")
    @PostMapping("/validate")
    @Permission(role = {"admin", "super_admin"})
    public ReturnResult<Map<String, Object>> validate(@RequestBody Map<String, Object> body) {
        String module = stringOf(body.get("module"));
        if (module.isBlank()) {
            return ReturnResult.error("module 不能为空");
        }
        PolicyValidationResult result;
        if (body.get("config") instanceof Map<?, ?> raw) {
            Map<String, Object> config = new LinkedHashMap<>();
            raw.forEach((k, v) -> config.put(String.valueOf(k), v));
            result = center.validateModule(module, config);
        } else {
            result = center.validate(module, stringOf(body.get("key")), body.get("value"));
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("module", module);
        view.put("valid", result.valid());
        view.put("message", result.message());
        return ReturnResult.ok(view);
    }

    /**
     * 整模块配置保存（前端表单提交口径）。
     *
     * @param module 模块键
     * @param config 键 → 值
     * @return 应用结果
     */
    @Operation(summary = "整模块保存")
    @PutMapping("/modules/{module}")
    @SysLog
    @Permission(role = {"admin", "super_admin"})
    public ReturnResult<Map<String, Object>> saveModule(@PathVariable String module,
                                                          @RequestBody Map<String, Object> config,
                                                          jakarta.servlet.http.HttpServletRequest request) {
        String traceId = PolicyTraceContext.current(request);
        PolicyTraceContext.bind(traceId);
        try {
            return saveModuleInternal(module, config, traceId);
        } finally {
            PolicyTraceContext.unbind();
        }
    }

    private ReturnResult<Map<String, Object>> saveModuleInternal(String module,
                                                                 Map<String, Object> config,
                                                                 String traceId) {
        List<Map<String, Object>> results = new ArrayList<>();
        PolicyApplyResult last = null;
        boolean anyFailed = false;
        boolean anyRestart = false;
        for (Map.Entry<String, Object> entry : config.entrySet()) {
            PolicyApplyResult one = center.save(module, entry.getKey(), entry.getValue(), null, "");
            last = one;
            anyFailed |= !one.applied() && !one.requiresRestart();
            anyRestart |= one.requiresRestart();
            results.add(applyView(module, one, entry.getKey()));
        }
        if (last == null) {
            last = new PolicyApplyResult(module, false, false, "空配置");
        }
        Map<String, Object> view = applyView(module, last);
        view.put("results", results);
        view.put("anyFailed", anyFailed);
        view.put("anyRestart", anyRestart);
        view.put("traceId", traceId);
        return ReturnResult.ok(view);
    }

    /**
     * 删除单键并回落默认。
     *
     * @param module 模块键
     * @param key    键名
     * @return 应用结果
     */
    @Operation(summary = "删除策略键")
    @DeleteMapping("/keys")
    @SysLog
    @Permission(role = {"admin", "super_admin"})
    public ReturnResult<Map<String, Object>> delete(@RequestParam String module, @RequestParam String key,
                                                     jakarta.servlet.http.HttpServletRequest request) {
        String traceId = PolicyTraceContext.current(request);
        PolicyTraceContext.bind(traceId);
        try {
            PolicyApplyResult result = center.delete(module, key);
            Map<String, Object> view = applyView(module, result);
            view.put("traceId", traceId);
            return ReturnResult.ok(view);
        } finally {
            PolicyTraceContext.unbind();
        }
    }

    /**
     * 触发模块重新应用当前配置（手工改文件后的补救）。
     *
     * @param module 模块键
     * @return 应用结果
     */
    @Operation(summary = "重新应用模块配置")
    @PostMapping("/modules/{module}/apply")
    @SysLog
    @Permission(role = {"admin", "super_admin"})
    public ReturnResult<Map<String, Object>> apply(@PathVariable String module,
                                                  jakarta.servlet.http.HttpServletRequest request) {
        String traceId = PolicyTraceContext.current(request);
        PolicyTraceContext.bind(traceId);
        try {
            PolicyModule target = center.modules().get(module);
            if (target == null) {
                Map<String, Object> view = applyView(module,
                        new PolicyApplyResult(module, false, false, "模块未注册"));
                view.put("traceId", traceId);
                return ReturnResult.ok(view);
            }
            PolicyApplyResult result = target.apply("manual", center.config(module));
            Map<String, Object> view = applyView(module, result);
            view.put("traceId", traceId);
            return ReturnResult.ok(view);
        } finally {
            PolicyTraceContext.unbind();
        }
    }

    /**
     * 模块健康快照：已注册模块 + 最近一次应用结果（不回读、不重新应用）。
     *
     * <p>页面角标用它汇总「有多少模块处于需重启 / 未应用状态」，
     * 不必逐模块点开。</p>
     *
     * @return 每模块一行
     */
    @Operation(summary = "策略模块健康")
    @GetMapping("/health")
    public ReturnResult<List<Map<String, Object>>> health() {
        return ReturnResult.ok(center.health());
    }

    /**
     * 导出全部策略行（备份 / 迁移用）。
     *
     * @param includeSecrets 是否含密钥明文（默认 false，密文只留掩码）
     * @return {rows, count, exportedAt}
     */
    @Operation(summary = "导出策略台账")
    @GetMapping("/export")
    @Permission(role = {"admin", "super_admin"})
    public ReturnResult<Map<String, Object>> export(
            @RequestParam(defaultValue = "false") boolean includeSecrets) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (PolicyRow row : center.exportRows()) {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("module", row.getModule());
            view.put("configKey", row.getConfigKey());
            view.put("configValue", !includeSecrets && isSecret(row.getConfigKey())
                    ? "******" : row.getConfigValue());
            view.put("valueType", row.getValueType());
            view.put("description", row.getDescription());
            rows.add(view);
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("rows", rows);
        view.put("count", rows.size());
        view.put("exportedAt", java.time.Instant.now().toString());
        return ReturnResult.ok(view);
    }

    /**
     * 导入策略行：逐行校验后落盘，逐行回执（不中断整批）。
     *
     * @param body {rows:[{module,configKey,configValue,valueType?,description?}]}
     * @return 逐行结果 + anyFailed
     */
    @Operation(summary = "导入策略台账")
    @PostMapping("/import")
    @SysLog
    @Permission(role = {"admin", "super_admin"})
    public ReturnResult<Map<String, Object>> importRows(@RequestBody Map<String, Object> body,
                                                        jakarta.servlet.http.HttpServletRequest request) {
        Object raw = body.get("rows");
        if (!(raw instanceof List<?> list)) {
            return ReturnResult.error("rows 必须是数组");
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                Map<String, Object> row = new LinkedHashMap<>();
                map.forEach((k, v) -> row.put(String.valueOf(k), v));
                rows.add(row);
            }
        }
        String traceId = PolicyTraceContext.current(request);
        PolicyTraceContext.bind(traceId);
        try {
            List<PolicyApplyResult> results = center.importRows(rows);
            List<Map<String, Object>> view = new ArrayList<>(results.size());
            boolean anyFailed = false;
            for (PolicyApplyResult one : results) {
                view.add(applyView(one.module(), one));
                anyFailed |= !one.applied() && !one.requiresRestart();
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("total", results.size());
            result.put("results", view);
            result.put("anyFailed", anyFailed);
            result.put("traceId", traceId);
            return ReturnResult.ok(result);
        } finally {
            PolicyTraceContext.unbind();
        }
    }

    /**
     * 策略快照列表（仅文件存储支持，新 → 旧）。
     *
     * @return 快照文件名
     */
    @Operation(summary = "策略快照列表")
    @GetMapping("/snapshots")
    public ReturnResult<List<String>> snapshots() {
        return ReturnResult.ok(center.snapshots());
    }

    /**
     * 立即留一份快照（手工留档 / 大改前兜底）。
     *
     * @return 留档后的快照列表
     */
    @Operation(summary = "手工留策略快照")
    @PostMapping("/snapshots")
    @SysLog
    @Permission(role = {"admin", "super_admin"})
    public ReturnResult<List<String>> snapshot() {
        if (store instanceof FilePolicyStore fileStore) {
            fileStore.snapshot();
        }
        return ReturnResult.ok(center.snapshots());
    }

    /**
     * 回滚到指定快照并逐模块重新应用。
     *
     * @param name 快照文件名（来自 {@code GET /snapshots}）
     * @return 逐模块应用结果
     */
    @Operation(summary = "回滚策略快照")
    @PostMapping("/rollback")
    @SysLog
    @Permission(role = {"admin", "super_admin"})
    public ReturnResult<Map<String, Object>> rollback(@RequestParam String name,
                                                      jakarta.servlet.http.HttpServletRequest request) {
        String traceId = PolicyTraceContext.current(request);
        PolicyTraceContext.bind(traceId);
        try {
            List<PolicyApplyResult> results = center.rollback(name);
            Map<String, Object> view = new LinkedHashMap<>();
            boolean anyFailed = false;
            List<Map<String, Object>> rows = new ArrayList<>(results.size());
            for (PolicyApplyResult one : results) {
                rows.add(applyView(one.module(), one));
                anyFailed |= !one.applied() && !one.requiresRestart();
            }
            view.put("snapshot", name);
            view.put("results", rows);
            view.put("anyFailed", anyFailed);
            view.put("traceId", traceId);
            return ReturnResult.ok(view);
        } finally {
            PolicyTraceContext.unbind();
        }
    }

    /**
     * 变更审计流水（最近 N 条，密钥掩码）。
     *
     * @param limit  最多条数（默认 100）
     * @param module 只看某模块（可空）
     * @param action 只看某动作（save / delete / reload，可空）
     * @return 审计条目列表（新→旧）
     */
    @Operation(summary = "策略变更审计")
    @GetMapping("/audit")
    public ReturnResult<List<Map<String, Object>>> audit(
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (PolicyAuditEntry entry : center.auditLog(limit)) {
            if (module != null && !module.isBlank() && !module.equals(entry.module())) {
                continue;
            }
            if (action != null && !action.isBlank() && !action.equalsIgnoreCase(entry.action())) {
                continue;
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("module", entry.module());
            view.put("configKey", entry.configKey());
            view.put("action", entry.action());
            view.put("valueSummary", entry.valueSummary());
            view.put("applied", entry.applied());
            view.put("requiresRestart", entry.requiresRestart());
            view.put("at", entry.at().toString());
            view.put("traceId", entry.traceId());
            result.add(view);
        }
        return ReturnResult.ok(result);
    }

    /**
     * 应用结果视图（不回显密钥）。
     *
     * @param module 模块键
     * @param result 应用结果
     * @return 视图映射
     */
    private Map<String, Object> applyView(String module, PolicyApplyResult result) {
        return applyView(module, result, null);
    }

    /**
     * 应用结果视图（带键名，供整模块逐键回执定位）。
     *
     * @param module 模块键
     * @param result 应用结果
     * @param key    本次保存的键名（可为空）
     * @return 视图映射
     */
    private Map<String, Object> applyView(String module, PolicyApplyResult result, String key) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("module", module);
        if (key != null) {
            view.put("key", key);
        }
        view.put("applied", result.applied());
        view.put("requiresRestart", result.requiresRestart());
        view.put("message", result.message());
        view.put("config", maskSecrets(center.config(module)));
        return view;
    }

    /**
     * 密钥掩码。
     *
     * @param config 配置
     * @return 掩码后的副本
     */
    private Map<String, Object> maskSecrets(Map<String, Object> config) {
        Map<String, Object> view = new LinkedHashMap<>();
        config.forEach((key, value) -> view.put(key, isSecret(key) ? "******" : value));
        return view;
    }

    /**
     * 是否密钥键。
     *
     * @param key 键名
     * @return true 表示密钥
     */
    private boolean isSecret(String key) {
        return key != null && SECRET_KEYS.stream().anyMatch(key::equalsIgnoreCase);
    }

    /**
     * 值转文本。
     *
     * @param value 原值
     * @return 文本（null 转空串）
     */
    private String stringOf(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
