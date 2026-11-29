package com.chua.starter.account.channel.support;

import com.chua.common.support.utils.CollectionUtils;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.account.channel.store.SysAccountChannelModel;

import java.util.*;

/** Shared metric-to-channel projection; callers own catalog lookup and persistence. */
public final class AccountChannelModelMetadata {
    private AccountChannelModelMetadata() {}
    private static final String[] PROVIDER_MODEL_METRIC_KEYS = {
            "price_input_per_musd", "price_output_per_musd",
            "price_cache_hit_per_musd", "price_cache_write_per_musd",
            "price_image_per_unit", "price_video_per_unit", "price_web_search_per_unit",
            "context_window_tokens", "max_output_tokens",
            "reasoning", "web_search", "image_input", "audio_input", "video_input",
            "pdf_input", "input_modalities", "output_modalities", "attachment",
            "temperature", "function_calling",
            "streaming", "async",
            "json_mode", "structured_output", "open_weights", "intelligence_index",
            "model_name", "model_family", "knowledge_cutoff", "release_date", "last_updated",
            "reasoning_efforts", "reasoning_option_types", "pricing_rules"
    };

    /** Apply the supplied snapshot, preserving configured columns and catalog precedence. */
    public static void enrich(SysAccountChannelModel row, Map<String,Object> current,
                              Map<String,Object> snapshot, Set<String> fromCatalog,
                              String source, String sourceUrl, long capturedAt) {
        for (String key : PROVIDER_MODEL_METRIC_KEYS) {
            Object value = snapshot.get(key);
            if (value == null) {
                continue;
            }
            if (fromCatalog.contains(key) && current.get(key) != null) {
                continue;
            }
            current.put(key, value);
        }
        // 能力键兼容：指标侧叫 reasoning，模型行历史口径叫 reasoning_model
        if (snapshot.get("reasoning") instanceof Boolean reasoning) {
            current.put("reasoning_model", reasoning);
        }
        if (source != null && !source.isBlank()) {
            current.put("metrics_source", source);
        }
        if (sourceUrl != null && !sourceUrl.isBlank()) {
            current.put("metrics_source_url", sourceUrl);
        }
        current.put("metrics_captured_at", capturedAt);

        Object context = snapshot.get("context_window_tokens");
        if (row.getContextWindow() == null && context instanceof Number number && number.longValue() > 0) {
            row.setContextWindow((int) Math.min(number.longValue(), Integer.MAX_VALUE));
        }
        Object maxOutput = snapshot.get("max_output_tokens");
        if (row.getMaxTokens() == null && maxOutput instanceof Number number && number.longValue() > 0) {
            row.setMaxTokens((int) Math.min(number.longValue(), Integer.MAX_VALUE));
        }
        // 指标回填实体列：family / knowledge / release_date / last_updated / modalities /
        // open_weights / attachment / reasoning / tool_call / temperature ——
        // 仅在实体列当前为空时回填，不覆盖管理员已填的值
        fillIfBlank(row::getFamily, value -> row.setFamily(value), str(snapshot, "model_family"));
        fillIfBlank(row::getKnowledge, row::setKnowledge, str(snapshot, "knowledge_cutoff"));
        fillIfBlank(row::getReleaseDate, row::setReleaseDate, str(snapshot, "release_date"));
        // last_updated：优先接口数据的 last_updated，缺失则用采集时间（capturedAt）
        fillIfBlank(row::getLastUpdated, row::setLastUpdated,
                firstNonBlank(str(snapshot, "last_updated"), isoOf(capturedAt)));
        if (row.getOpenWeights() == null && bool(snapshot, "open_weights") != null) {
            row.setOpenWeights(bool(snapshot, "open_weights"));
        }
        if (row.getAttachment() == null && bool(snapshot, "attachment") != null) {
            row.setAttachment(bool(snapshot, "attachment"));
        }
        if (row.getReasoning() == null && bool(snapshot, "reasoning") != null) {
            row.setReasoning(bool(snapshot, "reasoning"));
        }
        if (row.getToolCall() == null && bool(snapshot, "function_calling") != null) {
            row.setToolCall(bool(snapshot, "function_calling"));
        }
        if (row.getTemperatureSupported() == null && bool(snapshot, "temperature") != null) {
            row.setTemperatureSupported(bool(snapshot, "temperature"));
        }
        // modalities：优先显式 input_modalities，其次由 image/audio/video/pdf 布尔位组装
        if (row.getModalities() == null) {
            Map<String, Object> modalities = modalitiesOf(snapshot);
            if (!modalities.isEmpty()) {
                row.setModalities(modalities);
            }
        }
        // 思考档位：指标 reasoning_efforts（Models.dev reasoning_options 解析）→
        // capabilities[].thinking_efforts，仅在未配置时回填（与 applyThinkingEfforts 同存储口径）
        List<?> efforts = listOf(snapshot.get("reasoning_efforts"));
        if (!efforts.isEmpty() && !hasThinkingEfforts(row)) {
            applyThinkingEfforts(row, new ArrayList<>(efforts.stream()
                    .map(String::valueOf).collect(java.util.stream.Collectors.toList())));
        }
        row.setMetrics(current);
    }

    /**
     * 模型行是否已配置思考档位（capabilities[].thinking_efforts 非空）。
     * @param row 参数
     * @return 返回值
    */
    private static boolean hasThinkingEfforts(SysAccountChannelModel row) {
        List<Map<String, Object>> caps = row.getCapabilities();
        if (caps == null) {
            return false;
        }
        for (Map<String, Object> cap : caps) {
            Object efforts = cap.get("thinking_efforts");
            if (efforts instanceof List<?> list && !list.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 把思考档位写入行内 capabilities[].thinking_efforts（与 AccountChannelModelInput.applyThinkingEfforts 同款）。
     * @param efforts 参数
     * @param entity 参数
     * @return 返回值
    */
    private static void applyThinkingEfforts(SysAccountChannelModel entity, List<String> efforts) {
        if (efforts == null) {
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
        node.put("thinking_efforts", efforts);
    }

    /**
     * 宽松转字符串列表：非数组返回空列表。
     * @param value 对象
     * @return 返回值
    */
    private static List<Object> listOf(Object value) {
        if (value instanceof List<?> list) {
            return new ArrayList<>(list);
        }
        return List.of();
    }

    /**
     * 实体列为空时回填。
     *
     * @param getter    当前值读取
     * @param setter    回填写入
     * @param value     候选值（空则不写）
     */
    private static void fillIfBlank(java.util.function.Supplier<String> getter,
                                    java.util.function.Consumer<String> setter,
                                    String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        String current = getter.get();
        if (current == null || current.isBlank()) {
            setter.accept(value);
        }
    }

    /**
     * 取指标字符串（掐头去尾）。
     * @param Map<String 参数
     * @param key 字符串
     * @param metrics 参数
     * @return 返回值
    */
    private static String str(Map<String, Object> metrics, String key) {
        Object value = metrics.get(key);
        if (!(value instanceof String s) || s.isBlank()) {
            return null;
        }
        return s.trim();
    }

    /**
     * 取指标布尔。
     * @param Map<String 参数
     * @param key 字符串
     * @param metrics 参数
     * @return 参数
    */
    private static Boolean bool(Map<String, Object> metrics, String key) {
        Object value = metrics.get(key);
        if (value instanceof Boolean b) {
            return b;
        }
        if (value instanceof String s) {
            return "true".equalsIgnoreCase(s) || "1".equals(s);
        }
        return null;
    }

    /**
     * 毫秒时间戳 → ISO 时间（最后更新时间兜底口径）。
     * @param millis 长整数
     * @return 返回值
    */
    private static String isoOf(long millis) {
        try {
            return java.time.Instant.ofEpochMilli(millis)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate() + (millis > 0 ? " " + java.time.LocalTime.MIDNIGHT : "");
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 首非空值。
     * @param a 字符串
     * @param b 字符串
     * @return 返回值
    */
    private static String firstNonBlank(String a, String b) {
        return (a != null && !a.isBlank()) ? a : b;
    }

    /**
     * 由 input 模态与 output_modalities 组装 modalities Map。
     *
     * @param metrics 指标 Map
     * @return 非空时 {input:[...], output:[...]} 结构
     */
    private static Map<String, Object> modalitiesOf(Map<String, Object> metrics) {
        Map<String, Object> modalities = new LinkedHashMap<>(4);
        // 目录若明确给了输入模态（models.dev / 厂商控制台），以它为准：
        // 布尔位只能表达 image/audio/video/pdf 四类，补不出 vector / file。
        List<String> inputs = new ArrayList<>(4);
        for (Object item : listOf(metrics.get("input_modalities"))) {
            String text = item == null ? null : String.valueOf(item).trim().toLowerCase(java.util.Locale.ROOT);
            if (StringUtils.isNotEmpty(text) && !inputs.contains(text)) {
                inputs.add(text);
            }
        }
        if (inputs.isEmpty()) {
            inputs.add("text");
            Boolean image = bool(metrics, "image_input");
            if (Boolean.TRUE.equals(image)) {
                inputs.add("image");
            }
            Boolean audio = bool(metrics, "audio_input");
            if (Boolean.TRUE.equals(audio)) {
                inputs.add("audio");
            }
            Boolean video = bool(metrics, "video_input");
            if (Boolean.TRUE.equals(video)) {
                inputs.add("video");
            }
            Boolean pdf = bool(metrics, "pdf_input");
            if (Boolean.TRUE.equals(pdf)) {
                inputs.add("pdf");
            }
        }
        modalities.put("input", inputs);
        Object outputs = metrics.get("output_modalities");
        if (outputs instanceof List<?> outputList && !outputList.isEmpty()) {
            modalities.put("output", new ArrayList<>(outputList));
        } else {
            modalities.put("output", List.of("text"));
        }
        return modalities;
    }
}
