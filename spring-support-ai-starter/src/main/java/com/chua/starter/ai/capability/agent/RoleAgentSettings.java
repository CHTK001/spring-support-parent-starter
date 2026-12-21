package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.AgentMode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Parsed role-level Agent selection and execution overrides from {@code sys_ai_role.settings}. */
public record RoleAgentSettings(String type, String name, String runtimeProvider,
                                AgentRuntimeProfile.CapabilitySwitch mcp, List<String> mcpServers,
                                AgentRuntimeProfile.CapabilitySwitch subAgent, List<String> defaultSkills,
                                Boolean memory, Boolean planning, Integer maxToolIterations,
                                Long maxTotalTokens, AgentExecutionSettings execution,
                                Map<String, Object> executionOverrides) {

    private static final RoleAgentSettings EMPTY = new RoleAgentSettings(null, null, null, null, null, null,
            null, null, null, null, null, null, Map.of());

    /** Compatibility constructor for callers supplying a complete execution snapshot. */
    public RoleAgentSettings(String type, String name, String runtimeProvider,
                             AgentRuntimeProfile.CapabilitySwitch mcp, List<String> mcpServers,
                             AgentRuntimeProfile.CapabilitySwitch subAgent, List<String> defaultSkills,
                             Boolean memory, Boolean planning, Integer maxToolIterations,
                             Long maxTotalTokens, AgentExecutionSettings execution) {
        this(type, name, runtimeProvider, mcp, mcpServers, subAgent, defaultSkills, memory, planning,
                maxToolIterations, maxTotalTokens, execution,
                execution == null ? Map.of() : executionView(execution));
    }

    public RoleAgentSettings {
        mcpServers = mcpServers == null ? null : List.copyOf(mcpServers);
        defaultSkills = defaultSkills == null ? null : List.copyOf(defaultSkills);
        executionOverrides = immutableObject(executionOverrides == null ? Map.of() : executionOverrides);
    }

    /**
     * Parse settings JSON already decoded by the API layer.
     * @param settings role settings object
     * @return immutable role overrides
     */
    public static RoleAgentSettings from(Map<String, Object> settings) {
        if (settings == null || settings.isEmpty()) {
            return EMPTY;
        }
        Map<String, Object> agent = object(settings.get("agent"), "agent");
        Map<String, Object> strategy = new LinkedHashMap<>();
        mergeObject(strategy, settings.get("agentStrategy"), "agentStrategy");
        mergeObject(strategy, agent.get("strategy"), "agent.strategy");
        mergeObject(strategy, settings.get("strategy"), "strategy");

        String type = text(agent.get("type"), "agent.type");
        if (type != null && !List.of("main", "sub").contains(type.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("agent.type 必须为 main 或 sub");
        }
        String name = text(agent.get("name"), "agent.name");
        String runtime = text(agent.get("runtime_provider"), "agent.runtime_provider");
        Object runtimeValue = agent.get("runtime");
        if (runtime == null && runtimeValue instanceof String runtimeText) {
            runtime = text(runtimeText, "agent.runtime");
        }
        if (runtime == null && runtimeValue instanceof Map<?, ?> runtimeMap) {
            Map<String, Object> runtimeObject = object(runtimeMap, "agent.runtime");
            runtime = text(runtimeObject.get("provider"), "agent.runtime.provider");
            mergeObject(strategy, runtimeObject.get("strategy"), "agent.runtime.strategy");
        }
        if (runtime != null) {
            strategy.put("runtime_provider", runtime);
        }

        String mode = text(agent.get("mode"), "agent.mode");
        if (mode != null) {
            try {
                AgentMode.valueOf(mode.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException failure) {
                throw new IllegalArgumentException("agent.mode 不是受支持的编排模式", failure);
            }
            strategy.putIfAbsent("mode", mode);
        }

        AgentRuntimeProfile.CapabilitySwitch mcp = capability(strategy, "mcp_mode", "mcp");
        AgentRuntimeProfile.CapabilitySwitch subAgent = capability(strategy, "sub_agent_mode", null);
        List<String> mcpServers = stringList(strategy, "mcp_servers", "mcpServers");
        List<String> skills = stringList(strategy, "default_skills", "defaultSkills");
        Boolean memory = optionalBoolean(strategy, "memory");
        Boolean planning = optionalBoolean(strategy, "planning");
        Integer iterations = optionalInteger(strategy, "max_tool_iterations");
        Long tokens = optionalLong(strategy, "max_total_tokens", "max_tokens");
        return new RoleAgentSettings(type, name, runtime, mcp, mcpServers, subAgent, skills,
                memory, planning, iterations, tokens, null, strategy);
    }

    /**
     * Parse persisted JSON text.
     * @param json settings JSON; null is an empty configuration
     * @return parsed role overrides
     */
    public static RoleAgentSettings fromJson(String json) {
        if (json == null || json.isBlank()) {
            return EMPTY;
        }
        if (json.length() > 65_536) {
            throw new IllegalArgumentException("角色设置 JSON 超过允许大小");
        }
        try {
            Object parsed = new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, Object.class);
            return from(object(parsed, "settings"));
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalArgumentException("角色设置 JSON 格式无效", failure);
        }
    }

    /** Overlay only explicitly supplied role values over the platform or managed-agent profile. */
    public AgentRuntimeProfile apply(AgentRuntimeProfile base) {
        AgentRuntimeProfile source = base == null ? AgentRuntimeProfile.DEFAULT : base;
        AgentExecutionSettings mergedExecution = executionOverrides.isEmpty()
                ? source.execution() : mergeExecution(source.execution(), executionOverrides);
        return new AgentRuntimeProfile(
                name == null ? source.agentName() : name,
                mcp == null ? source.mcp() : mcp,
                mcpServers == null ? source.mcpServers() : mcpServers,
                subAgent == null ? source.subAgent() : subAgent,
                defaultSkills == null ? source.defaultSkills() : defaultSkills,
                memory == null ? source.memory() : memory,
                planning == null ? source.planning() : planning,
                maxToolIterations == null ? source.maxToolIterations() : maxToolIterations,
                maxTotalTokens == null ? source.maxTotalTokens() : maxTotalTokens,
                mergedExecution);
    }

    private static AgentExecutionSettings mergeExecution(AgentExecutionSettings base, Map<String, Object> override) {
        Map<String, Object> merged = executionView(base);
        for (Map.Entry<String, Object> entry : override.entrySet()) {
            String key = entry.getKey();
            if (List.of("decision", "retry", "compression").contains(key)) {
                Map<String, Object> nested = new LinkedHashMap<>(object(merged.get(key), key));
                nested.putAll(object(entry.getValue(), key));
                merged.put(key, nested);
            } else {
                merged.put(key, entry.getValue());
            }
        }
        return AgentExecutionSettings.from(merged);
    }

    private static Map<String, Object> immutableObject(Map<String, Object> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> result.put(key, value instanceof Map<?, ?> nested
                ? immutableObject(object(nested, key)) : value instanceof List<?> list
                ? java.util.Collections.unmodifiableList(new ArrayList<>(list)) : value));
        return java.util.Collections.unmodifiableMap(result);
    }

    private static Map<String, Object> executionView(AgentExecutionSettings value) {
        AgentExecutionSettings source = value == null ? AgentExecutionSettings.DEFAULT : value;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("runtime_provider", source.runtimeProvider());
        result.put("mode", source.mode() == null ? null : source.mode().name());
        result.put("shell_tool", source.shellTool());
        result.put("plan_max_task", source.planMaxTask());
        result.put("decision", source.decision().view());
        result.put("retry", source.retry().view());
        result.put("compression", source.compression().view());
        return result;
    }

    private static AgentRuntimeProfile.CapabilitySwitch capability(Map<String, Object> source, String key, String legacy) {
        Object value = source.containsKey(key) ? source.get(key) : legacy == null ? null : source.get(legacy);
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            String normalized = text.trim().toLowerCase(Locale.ROOT);
            if (normalized.equals("on") || normalized.equals("true") || normalized.equals("1")) {
                return AgentRuntimeProfile.CapabilitySwitch.ON;
            }
            if (normalized.equals("off") || normalized.equals("false") || normalized.equals("0")) {
                return AgentRuntimeProfile.CapabilitySwitch.OFF;
            }
            if (normalized.equals("inherit")) {
                return AgentRuntimeProfile.CapabilitySwitch.INHERIT;
            }
        }
        if (value instanceof Boolean flag) {
            return flag ? AgentRuntimeProfile.CapabilitySwitch.ON : AgentRuntimeProfile.CapabilitySwitch.OFF;
        }
        throw new IllegalArgumentException(key + " 必须为 on / off / inherit 或布尔值");
    }

    private static List<String> stringList(Map<String, Object> source, String key, String alternate) {
        Object raw = source.containsKey(key) ? source.get(key) : source.get(alternate);
        if (raw == null) {
            return null;
        }
        List<String> result = new ArrayList<>();
        if (raw instanceof List<?> values) {
            for (Object item : values) {
                if (!(item instanceof String text) || text.isBlank()) {
                    throw new IllegalArgumentException(key + " 必须是非空文本清单");
                }
                if (!result.contains(text.trim())) {
                    result.add(text.trim());
                }
            }
        } else if (raw instanceof String text) {
            for (String item : text.split(",")) {
                if (!item.isBlank() && !result.contains(item.trim())) result.add(item.trim());
            }
        } else {
            throw new IllegalArgumentException(key + " 必须为数组或逗号分隔文本");
        }
        return List.copyOf(result);
    }

    private static Boolean optionalBoolean(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw new IllegalArgumentException(key + " 必须为布尔值");
    }

    private static Integer optionalInteger(Map<String, Object> source, String key) {
        Long value = optionalLong(source, key);
        if (value == null) {
            return null;
        }
        if (value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(key + " 超出 int 范围");
        }
        return value.intValue();
    }

    private static Long optionalLong(Map<String, Object> source, String key, String alternate) {
        Object value = source.containsKey(key) ? source.get(key) : source.get(alternate);
        if (value == null) {
            return null;
        }
        try {
            if (!(value instanceof Number) && !(value instanceof String)) {
                throw new NumberFormatException();
            }
            long result = new java.math.BigDecimal(value.toString()).longValueExact();
            if (result < 0) {
                throw new NumberFormatException();
            }
            return result;
        } catch (ArithmeticException | NumberFormatException failure) {
            throw new IllegalArgumentException(key + " 必须为非负整数", failure);
        }
    }

    private static Long optionalLong(Map<String, Object> source, String key) {
        return optionalLong(source, key, "__no-alternate__");
    }

    private static Map<String, Object> object(Object raw, String label) {
        if (raw == null) {
            return Map.of();
        }
        if (!(raw instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException(label + " 必须为对象");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((key, value) -> {
            if (!(key instanceof String text)) {
                throw new IllegalArgumentException(label + " 包含非文本字段名");
            }
            result.put(text, value);
        });
        return result;
    }

    private static void mergeObject(Map<String, Object> target, Object raw, String label) {
        if (raw == null) {
            return;
        }
        target.putAll(object(raw, label));
    }

    private static String text(Object raw, String label) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof String value)) {
            throw new IllegalArgumentException(label + " 必须为文本");
        }
        return value.isBlank() ? null : value.trim();
    }
}
