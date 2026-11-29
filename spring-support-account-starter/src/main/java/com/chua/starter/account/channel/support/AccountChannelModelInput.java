package com.chua.starter.account.channel.support;

import com.chua.common.support.utils.CollectionUtils;
import com.chua.starter.account.channel.store.SysAccountChannelModel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Channel model input mapping owned by the account module.
 * Validation remains with the calling command; mapping preserves absent and null fields.
 */
public final class AccountChannelModelInput {

    private AccountChannelModelInput() {
    }

    /**
     * 由模型输入构造模型实体（新建）。
     * @param providerId 提供者标识
     * @param input 输入
     * @param modelName validated model name
     * @param now now
     * @return 转为模型实体的结果
     */
    @SuppressWarnings("unchecked")
    public static SysAccountChannelModel toModelEntity(String providerId, Map<String, Object> input, long now, String modelName) {
        SysAccountChannelModel e = new SysAccountChannelModel();
        e.setProviderId(providerId);
        e.setModel(modelName);
        e.setAlias(str(input, "alias"));
        e.setEnabled(bool(input, "enabled", true));
        e.setSortOrder(intv(input, "sort_order", 0));
        e.setDescription(str(input, "description"));
    // 窗口与采样参数：模型弹框填了就落库；留空表示「未指定」，
    // 前端模型卡片会回退到指标表（sys_ai_model_metrics）里的官方值
        e.setContextWindow(intOrNull(input, "context_window"));
        e.setMaxTokens(intOrNull(input, "max_tokens"));
        e.setTemperature(dblOrNull(input, "temperature"));
        e.setTopP(dblOrNull(input, "top_p"));
        e.setFrequencyPenalty(dblOrNull(input, "frequency_penalty"));
        // 模型能力列表直接保存原始数据
        Object capsObj = input.get("capabilities");
        if (capsObj instanceof List<?> capsList) {
            List<Map<String, Object>> caps = new ArrayList<>(8); // 能力数量不可预估
            for (Object c : capsList) {
                if (c instanceof Map<?, ?> m) {
                    caps.add((Map<String, Object>) m);
                }
            }
            e.setCapabilities(caps);
        } else {
            e.setCapabilities(new ArrayList<>(1));
        }
        // 生成参数（参考图 / 张数上限 / 分辨率列表 / 时长列表 / 步数区间）：
        // 复用 capabilities[].generate 节点，不新增数据库字段
        applyGenerateConfig(e, input.get("generate"));
        // 思考强度档位（none/minimal/low/medium/high/max）：
        // 同样复用 capabilities[].thinking_efforts
        applyThinkingEfforts(e, input.get("thinking_efforts"));
        // 指标回填字段（实体列，同步价格回填 + 编辑可改）
        e.setFamily(str(input, "family"));
        e.setKnowledge(str(input, "knowledge"));
        e.setReleaseDate(str(input, "release_date"));
        e.setLastUpdated(str(input, "last_updated"));
        e.setModalities(toModalitiesMap(input.get("modalities")));
        e.setOpenWeights(boolOrNull(input, "open_weights"));
        e.setAttachment(boolOrNull(input, "attachment"));
        e.setReasoning(boolOrNull(input, "reasoning"));
        e.setToolCall(boolOrNull(input, "tool_call"));
        e.setTemperatureSupported(boolOrNull(input, "temperature_supported"));
        // 指标数据直接保存延迟、智能和输出速度等原始数据
        Object metricsObj = input.get("metrics");
        if (metricsObj instanceof Map<?, ?> metricsMap) {
            e.setMetrics((Map<String, Object>) metricsMap);
        }
        e.setCreatedAt(now);
        e.setUpdatedAt(now);
        return e;
    }

    /**
     * 把模型输入应用到已有实体（更新，替换完整能力集）。
     * @param e e
     * @param input 输入
     */
    @SuppressWarnings("unchecked")
    public static void applyModelInput(SysAccountChannelModel e, Map<String, Object> input) {
        if (input.containsKey("alias")) {
            e.setAlias(str(input, "alias"));
        }
        if (input.containsKey("enabled")) {
            e.setEnabled(bool(input, "enabled", e.getEnabled()));
        }
        if (input.containsKey("sort_order")) {
            e.setSortOrder(intv(input, "sort_order", e.getSortOrder()));
        }
        if (input.containsKey("description")) {
            e.setDescription(str(input, "description"));
        }
    // 窗口与采样参数：按字段存在与否覆盖，允许显式传 null 清空
        if (input.containsKey("context_window")) {
            e.setContextWindow(intOrNull(input, "context_window"));
        }
        if (input.containsKey("max_tokens")) {
            e.setMaxTokens(intOrNull(input, "max_tokens"));
        }
        if (input.containsKey("temperature")) {
            e.setTemperature(dblOrNull(input, "temperature"));
        }
        if (input.containsKey("top_p")) {
            e.setTopP(dblOrNull(input, "top_p"));
        }
        if (input.containsKey("frequency_penalty")) {
            e.setFrequencyPenalty(dblOrNull(input, "frequency_penalty"));
        }
        if (input.containsKey("capabilities")) {
            Object capsObj = input.get("capabilities");
            if (capsObj instanceof List<?> capsList) {
List<Map<String, Object>> caps = new ArrayList<>(8); // 能力数量不可预估
                for (Object c : capsList) {
                    if (c instanceof Map<?, ?> m) {
                        caps.add((Map<String, Object>) m);
                    }
                }
                e.setCapabilities(caps);
            }
        }
        // 生成参数：按字段存在与否覆盖（复用 capabilities[].generate 节点）
        if (input.containsKey("generate")) {
            applyGenerateConfig(e, input.get("generate"));
        }
        // 思考强度档位：按字段存在与否覆盖（复用 capabilities[].thinking_efforts 节点）
        if (input.containsKey("thinking_efforts")) {
            applyThinkingEfforts(e, input.get("thinking_efforts"));
        }
        if (input.containsKey("metrics")) {
            Object metricsObj = input.get("metrics");
            if (metricsObj instanceof Map<?, ?> metricsMap) {
                e.setMetrics((Map<String, Object>) metricsMap);
            } else {
                e.setMetrics(null);
            }
        }
    }

    /**
     * 把请求体中的生成参数写入实体的 {@code capabilities[].generate} 节点。
     *
     * <p>capabilities 为空时会先建一条空记录，保证 generate 有处安放；整段生成参数
     * 复用已有 JSON 列，不新增数据库字段。</p>
     *
     * @param entity 模型实体（原地修改）
     * @param raw    请求体中的 generate 对象，可为 null（表示不处理）
     */
    @SuppressWarnings("unchecked")
    private static void applyGenerateConfig(SysAccountChannelModel entity, Object raw) {
        if (raw == null) {
            return;
        }
        Map<String, Object> gen;
        if (raw instanceof Map<?, ?> map) {
            gen = (Map<String, Object>) map;
        } else {
            return;
        }
        List<Map<String, Object>> caps = entity.getCapabilities();
        if (CollectionUtils.isEmpty(caps)) {
            caps = new ArrayList<>(1);
            caps.add(new LinkedHashMap<>(4));
            entity.setCapabilities(caps);
        }
        Map<String, Object> node = caps.getFirst();
        if (node == null) {
            node = new LinkedHashMap<>(4);
            caps.set(0, node);
        }
        node.put("generate", gen);
    }

    /**
     * 把请求体中的思考强度档位写入实体的 {@code capabilities[].thinking_efforts} 节点。
     *
     * <p>与 {@link #applyGenerateConfig} 同款：整段档位清单复用已有 JSON 列，不新增
     * 数据库字段；空列表表示「未配置」——前端按默认集合（low/medium/high/max）兜底。</p>
     *
     * @param entity 模型实体
     * @param raw    档位清单（List&lt;String&gt;；null 表示本次不改动）
     */
    @SuppressWarnings("unchecked")
    private static void applyThinkingEfforts(SysAccountChannelModel entity, Object raw) {
        if (!(raw instanceof List<?> list)) {
            return;
        }
        List<String> efforts = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item != null && !String.valueOf(item).isBlank()) {
                efforts.add(String.valueOf(item).trim());
            }
        }
        List<Map<String, Object>> caps = entity.getCapabilities();
        if (CollectionUtils.isEmpty(caps)) {
            caps = new ArrayList<>(1);
            caps.add(new LinkedHashMap<>(4));
            entity.setCapabilities(caps);
        }
        Map<String, Object> node = caps.getFirst();
        if (node == null) {
            node = new LinkedHashMap<>(4);
            caps.set(0, node);
        }
        node.put("thinking_efforts", efforts);
    }

    /**
     * toModalitiesMap：归一化 inputs。 input / output 模态为字符串列表的 Map。
     *
     * <p>接受 {@code {input:[...], output:[...]}} 结构或 null；字符串值视为
     * 逗号分隔列表。返回值可变，便于后续写入实体。</p>
     *
     * @param value 原始值
     * @return 归一化的 Map；无有效内容时返回空 Map
     */
    private static Map<String, Object> toModalitiesMap(Object value) {
        Map<String, Object> result = new java.util.LinkedHashMap<>(2);
        List<String> reduced = new java.util.ArrayList<>(6);
        if (value instanceof Map<?, ?> raw) {
            Object in = raw.get("input");
            reduced.clear();
            collectModalityItems(in, reduced);
            if (!reduced.isEmpty()) {
                result.put("input", reduced);
            }
            Object out = raw.get("output");
            reduced = new java.util.ArrayList<>(6);
            collectModalityItems(out, reduced);
            if (!reduced.isEmpty()) {
                result.put("output", reduced);
            }
        }
        return result;
    }

    /**
     * collectModalityItems：把模态字段值规整成字符串列表（字符串按逗号拆分）。
     * @param value 原始值
     * @param target 收集目标
     */
    private static void collectModalityItems(Object value, List<String> target) {
        if (value instanceof java.util.Collection<?> coll) {
            for (Object item : coll) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    target.add(String.valueOf(item).trim());
                }
            }
        } else if (value != null && !String.valueOf(value).isBlank()) {
            for (String part : String.valueOf(value).split(",")) {
                if (!part.isBlank()) {
                    target.add(part.trim());
                }
            }
        }
    }

    /**
     * str。
     * @param map 映射
     * @param key Key
     * @return str的结果
     */
    public static String str(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v);
        return s.isBlank() ? null : s;
    }

    /**
     * bool。
     * @param map 映射
     * @param key Key
     * @param def def
     * @return bool的结果
     */
    public static boolean bool(Map<String, Object> map, String key, boolean def) {
        Object v = map.get(key);
        if (v == null) {
            return def;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        return Boolean.parseBoolean(String.valueOf(v));
    }

    /**
     * boolOrNull：可空的布尔（前端未传时保持 null，不覆盖指标回填值）。
     * @param map 映射
     * @param key Key
     * @return Boolean 或 null
     */
    public static Boolean boolOrNull(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        String s = String.valueOf(v);
        if (s.isBlank() || "null".equalsIgnoreCase(s)) {
            return null;
        }
        return Boolean.parseBoolean(s);
    }

    /**
     * intv。
     * @param map 映射
     * @param key Key
     * @param def def
     * @return intv的结果
     */
    public static int intv(Map<String, Object> map, String key, int def) {
        Object v = map.get(key);
        if (v == null) {
            return def;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(v));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    /**
     * 取可空整数值（缺省 / 空串 / 非数字一律返回 null）。
     *
     * <p>用于「未指定即回退指标表」的窗口类字段：null 与 0 语义不同，
     * 不能用 {@link #intv(Map, String, int)} 的默认值表达。</p>
     *
     * @param map 映射
     * @param key Key
     * @return 解析结果，无法解析时为 null
     */
    public static Integer intOrNull(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 取可空小数值（缺省 / 空串 / 非数字一律返回 null）。
     *
     * @param map 映射
     * @param key Key
     * @return 解析结果，无法解析时为 null
     */
    public static Double dblOrNull(Map<String, Object> map, String key) {
        Object v = map.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return Double.valueOf(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
