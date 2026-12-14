package com.chua.starter.common.support.api.policy;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 统一策略中心（门户）。
 *
 * <p>职责只有三件：① 模块注册台账（{@link PolicyModule}）；② 配置存取
 * （落 {@link PolicyStore}，默认文件模式）；③ 保存后通知模块
 * {@link PolicyModule#apply} 真实落运行时，并把「已生效 / 需重启」如实回执。
 * 业务规则不在这里实现：限流/黑白名单归 system，OAuth 配置归 oauth，
 * AI 审查归 common-ai，各自以 {@link PolicyModule} 适配器注册进来。</p>
 *
 * <p>配置优先级：文件策略（本中心）&gt; YAML（{@code plugin.policy.*} 与各模块
 * {@code plugin.api.*}）&gt; 代码默认。模块里读不到文件值时就用 YAML/默认值，
 * 不因策略文件缺失而报错。</p>
 */
@Slf4j
public class PolicyCenter {

    /**
     * 模块台账（键 → 模块实现）。
     */
    private final Map<String, PolicyModule> modules = new ConcurrentHashMap<>();

    /**
     * 配置存储。
     */
    private final PolicyStore store;

    /**
     * 内存镜像（存储不可用或未落盘时的兜底，启动后由文件/ YAML 填充）。
     */
    private final Map<String, Map<String, Object>> memory = new ConcurrentHashMap<>();

    /**
     * 构造。
     *
     * @param store 配置存储
     */
    public PolicyCenter(PolicyStore store) {
        this.store = store;
    }

    /**
     * 注册模块（同名后注册覆盖先注册，台账只保留一份）。
     *
     * @param module 模块实现
     */
    public void register(PolicyModule module) {
        if (module == null || module.name() == null) {
            return;
        }
        modules.put(module.name(), module);
        log.info("[policy] 策略模块已注册: {}（{}），键: {}", module.name(), module.displayName(), module.keys());
    }

    /**
     * 注册多个模块。
     *
     * @param modules 模块集合
     */
    public void registerAll(Collection<PolicyModule> modules) {
        if (modules == null) {
            return;
        }
        for (PolicyModule module : modules) {
            register(module);
        }
    }

    /**
     * 已注册模块台账。
     *
     * @return 模块键 → 实现
     */
    public Map<String, PolicyModule> modules() {
        return Map.copyOf(modules);
    }

    /**
     * 读取模块完整配置：文件策略优先，内存镜像兜底。
     *
     * @param module 模块键
     * @return 键 → 值（字符串/布尔/数字已归一）
     */
    public Map<String, Object> config(String module) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, String> stored = store.getModuleConfig(module);
        stored.forEach((key, value) -> result.put(key, normalize(value)));
        memory.getOrDefault(module, Map.of()).forEach(result::putIfAbsent);
        return result;
    }

    /**
     * 读取单个配置值。
     *
     * @param module    模块键
     * @param configKey 键名
     * @return 值，不存在返回 null
     */
    public Object get(String module, String configKey) {
        Object value = config(module).get(configKey);
        return value;
    }

    /**
     * 保存单键并立即通知模块应用（热更新）。
     *
     * @param module      模块键
     * @param configKey   键名
     * @param value       值（布尔/数字/字符串/列表，列表以逗号分隔落盘）
     * @param valueType   值类型提示
     * @param description 说明
     * @return 应用结果（未注册模块返回 applied=false 且说明原因）
     */
    public PolicyApplyResult save(String module, String configKey, Object value, String valueType, String description) {
        String text = flatten(value);
        store.put(module, configKey, text, valueType == null ? inferType(value) : valueType, description);
        memory.computeIfAbsent(module, key -> new ConcurrentHashMap<>()).put(configKey, normalize(text));
        return applyTo(module);
    }

    /**
     * 删除单键并重新应用模块（回落 YAML/默认）。
     *
     * @param module    模块键
     * @param configKey 键名
     * @return 应用结果
     */
    public PolicyApplyResult delete(String module, String configKey) {
        store.delete(module, configKey);
        Map<String, Object> mirror = memory.get(module);
        if (mirror != null) {
            mirror.remove(configKey);
        }
        return applyTo(module);
    }

    /**
     * 启动时把文件中的配置逐模块应用一次。
     *
     * @return 逐模块应用结果
     */
    public List<PolicyApplyResult> loadAllOnStartup() {
        List<PolicyApplyResult> results = new ArrayList<>();
        for (String name : modules.keySet()) {
            results.add(applyTo(name));
        }
        return results;
    }

    /**
     * 把模块当前配置推给模块实现应用。
     *
     * @param module 模块键
     * @return 应用结果
     */
    private PolicyApplyResult applyTo(String module) {
        PolicyModule target = modules.get(module);
        if (target == null) {
            return new PolicyApplyResult(module, false, false,
                    "策略模块未注册: " + module + "（已保存，装配对应模块后生效）");
        }
        try {
            PolicyApplyResult result = target.apply("save", config(module));
            log.info("[policy] 模块 {} 应用完成: applied={}, requiresRestart={}, note={}",
                    module, result.applied(), result.requiresRestart(), result.message());
            return result;
        } catch (RuntimeException e) {
            log.warn("[policy] 模块 {} 应用失败: {}", module, e.getMessage());
            return new PolicyApplyResult(module, false, false, "应用失败: " + e.getMessage());
        }
    }

    /**
     * 值文本归一：布尔/数字转原生形态，其余保持字符串。
     *
     * @param text 值文本
     * @return 归一后的值
     */
    public static Object normalize(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if ("true".equalsIgnoreCase(trimmed)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(trimmed)) {
            return Boolean.FALSE;
        }
        try {
            if (trimmed.contains(".")) {
                return Double.parseDouble(trimmed);
            }
            return Long.parseLong(trimmed);
        } catch (NumberFormatException e) {
            return text;
        }
    }

    /**
     * 值落盘形态：列表逗号分隔，其余标准文本。
     *
     * @param value 原值
     * @return 文本
     */
    public static String flatten(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Collection<?> collection) {
            List<String> parts = new ArrayList<>();
            for (Object item : collection) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    parts.add(String.valueOf(item).trim());
                }
            }
            return String.join(",", parts);
        }
        return String.valueOf(value);
    }

    /**
     * 按值推断类型提示。
     *
     * @param value 原值
     * @return boolean / number / list / string
     */
    public static String inferType(Object value) {
        if (value instanceof Boolean) {
            return "boolean";
        }
        if (value instanceof Number) {
            return "number";
        }
        if (value instanceof Collection<?>) {
            return "list";
        }
        return "string";
    }
}
