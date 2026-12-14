package com.chua.starter.common.support.api.policy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存策略存储兜底：宿主未引 datasource（无 file 引擎）时使用，
 * 配置只存进程内存，重启不保；策略中心其余能力（台账/热更新/回执）不变。
 */
public class MemoryPolicyStore implements PolicyStore {

    /**
     * 行存储（模块 → 键 → 行）。
     */
    private final Map<String, Map<String, PolicyRow>> rows = new ConcurrentHashMap<>();

    @Override
    public Map<String, String> getModuleConfig(String module) {
        Map<String, String> result = new LinkedHashMap<>();
        Map<String, PolicyRow> moduleRows = rows.getOrDefault(module, Map.of());
        moduleRows.forEach((key, row) -> result.put(key, row.getConfigValue()));
        return result;
    }

    @Override
    public List<PolicyRow> listAll() {
        List<PolicyRow> result = new ArrayList<>();
        rows.values().forEach(moduleRows -> result.addAll(moduleRows.values()));
        result.sort((a, b) -> {
            int byModule = String.valueOf(a.getModule()).compareTo(String.valueOf(b.getModule()));
            return byModule != 0 ? byModule : String.valueOf(a.getConfigKey()).compareTo(String.valueOf(b.getConfigKey()));
        });
        return result;
    }

    @Override
    public String get(String module, String configKey) {
        return getModuleConfig(module).get(configKey);
    }

    @Override
    public int put(String module, String configKey, String configValue, String valueType, String description) {
        Map<String, PolicyRow> moduleRows = rows.computeIfAbsent(module, key -> new ConcurrentHashMap<>());
        moduleRows.put(configKey, new PolicyRow(module, configKey, configValue == null ? "" : configValue,
                valueType == null ? "string" : valueType, description == null ? "" : description, "true", null));
        return 1;
    }

    @Override
    public int delete(String module, String configKey) {
        Map<String, PolicyRow> moduleRows = rows.get(module);
        if (moduleRows == null) {
            return 0;
        }
        return moduleRows.remove(configKey) == null ? 0 : 1;
    }

    @Override
    public int replaceModule(String module, Map<String, String> config) {
        rows.put(module, new ConcurrentHashMap<>());
        int written = 0;
        for (Map.Entry<String, String> entry : config.entrySet()) {
            written += put(module, entry.getKey(), entry.getValue(), FilePolicyStore.inferType(entry.getValue()), "");
        }
        return written;
    }

    /**
     * 当前模块行快照（测试用）。
     *
     * @param module 模块键
     * @return 行快照
     */
    public Map<String, PolicyRow> snapshot(String module) {
        return Collections.unmodifiableMap(rows.getOrDefault(module, Map.of()));
    }
}
