package com.chua.starter.account.channel.view;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.store.SysAccountChannelModel;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Model asset projection, usable with or without runtime contributors. */
@Service
@RequiredArgsConstructor
public class AccountChannelModelView {

    /** Runtime contributors are optional and never perform asset writes. */
    private final ObjectProvider<AccountChannelModelViewContributor> viewContributors;

    /**
     * 构造 提供者模型响应（含任务能力数组），并从缓存快照合并价格/延迟/速度等指标。
     * @param provider 提供者
     * @param model 模型
     * @return 转为提供者模型响应的结果
     */
    public Map<String, Object> toResponse(SysAccountChannel provider, SysAccountChannelModel model) {
        Map<String, Object> map = new LinkedHashMap<>(20);
        map.put("provider_id", provider.getProviderId());
        map.put("model", model.getModel());
        map.put("id", provider.getProviderId() + ":" + model.getModel());
        map.put("modelType", "text");
        map.put("enabled", model.getEnabled());
        map.put("sort_order", model.getSortOrder());
        if (model.getAlias() != null) {
            map.put("alias", model.getAlias());
        }
        if (model.getDescription() != null) {
            map.put("description", model.getDescription());
        }
        // 窗口与采样参数为空表示未指定，前端卡片据此回退到指标表中的官方值
        map.put("context_window", model.getContextWindow());
        map.put("max_tokens", model.getMaxTokens());
        map.put("temperature", model.getTemperature());
        map.put("top_p", model.getTopP());
        map.put("frequency_penalty", model.getFrequencyPenalty());
        // 指标回填字段：实体列 + metrics JSON 双存（同步价格时自动回填，编辑可改）
        if (model.getFamily() != null) {
            map.put("family", model.getFamily());
        }
        if (model.getKnowledge() != null) {
            map.put("knowledge", model.getKnowledge());
        }
        if (model.getReleaseDate() != null) {
            map.put("release_date", model.getReleaseDate());
        }
        if (model.getLastUpdated() != null) {
            map.put("last_updated", model.getLastUpdated());
        }
        if (model.getModalities() != null && !model.getModalities().isEmpty()) {
            map.put("modalities", model.getModalities());
        }
        map.put("open_weights", model.getOpenWeights());
        map.put("attachment", model.getAttachment());
        map.put("reasoning", model.getReasoning());
        map.put("tool_call", model.getToolCall());
        map.put("temperature_supported", model.getTemperatureSupported());
        viewContributors.orderedStream().forEach(contributor -> contributor.contributeRuntimeFields(provider, model, map));
        List<Map<String, Object>> caps = model.getCapabilities() != null
                ? model.getCapabilities().stream().map(this::toCapabilityResponse).collect(Collectors.toList())
                : new ArrayList<>(1);
        map.put("capabilities", caps);
        // 生成参数（参考图 / 张数上限 / 分辨率列表 / 时长列表 / 步数区间）：
        // 原样回传 capabilities[].generate 节点，前端编辑时原样带回即可
        if (caps.stream().anyMatch(c -> c.get("generate") != null)) {
            map.put("generate", caps.stream()
                    .map(c -> c.get("generate"))
                    .filter(java.util.Objects::nonNull)
                    .findFirst()
                    .orElse(null));
        }
        // 思考强度档位：与 generate 同款——原样回传 capabilities[].thinking_efforts，
        // 缺省不返回该键，前端按默认集合（low/medium/high/max）处理
        if (caps.stream().anyMatch(c -> c.get("thinking_efforts") != null)) {
            map.put("thinking_efforts", caps.stream()
                    .map(c -> c.get("thinking_efforts"))
                    .filter(java.util.Objects::nonNull)
                    .findFirst()
                    .orElse(null));
        }
        // 图片输入输出细化（张数 / 参考图）：与 generate 同款——原样回传 capabilities[].image，
        // 缺省不返回该键，前端编辑弹窗按 null / false 兜底
        if (caps.stream().anyMatch(c -> c.get("image") != null)) {
            map.put("image", caps.stream()
                    .map(c -> c.get("image"))
                    .filter(java.util.Objects::nonNull)
                    .findFirst()
                    .orElse(null));
        }
        // 模型指标优先使用自身配置，再从缓存快照补充价格、延迟、智能和速度数据
        Map<String, Object> metrics = model.getMetrics() != null
                ? new LinkedHashMap<>(model.getMetrics())
                : new LinkedHashMap<>(4);
        viewContributors.orderedStream().forEach(contributor -> contributor.enrichMetrics(provider, model, metrics));
        if (!metrics.isEmpty()) {
            map.put("metrics", metrics);
        }
        map.put("created_at", model.getCreatedAt());
        map.put("updated_at", model.getUpdatedAt());
        return map;
    }

    /**
     * 构造单任务能力响应（含最近健康探测结果回显）。
     * @param cap 模型能力配置映射
     * @return 转为capability响应的结果
     */
    private Map<String, Object> toCapabilityResponse(Map<String, Object> cap) {
        Map<String, Object> map = new LinkedHashMap<>(14);
        map.put("task", cap.get("task"));
        map.put("traits", cap.get("traits") != null ? cap.get("traits") : List.of());
        map.put("protocol", cap.get("protocol"));
        // Web 浏览器推理的脚本路径：与 protocol 同级显式透传，
        // 供前端按模型动态 import 对应的推理 JS 模块
        if (cap.get("js_path") != null) {
            map.put("js_path", cap.get("js_path"));
        }
        map.put("connection_role", cap.get("connection_role"));
        // OCR/人脸组合模型细分类型：与 generate 同理，必须显式透传，
        // 否则数据库虽已保存，前端刷新后只能看到粗类型。
        if (cap.get("subtype") != null) {
            map.put("subtype", cap.get("subtype"));
        }
        // 生成参数节点：白名单式构造会丢字段，这里显式透传，供模型弹框回显与编辑
        if (cap.get("generate") != null) {
            map.put("generate", cap.get("generate"));
        }
        // 思考强度档位（low/medium/high/max）：与 generate 同理，显式透传，
        // 供模型管理弹框回显与编辑；未配置时前端回退到默认集合
        if (cap.get("thinking_efforts") != null) {
            map.put("thinking_efforts", cap.get("thinking_efforts"));
        }
        // 图片输入输出细化（张数 / 参考图）：与 generate 同理，显式透传，
        // 供模型弹框回显与编辑；未配置时缺省不返回该键
        if (cap.get("image") != null) {
            map.put("image", cap.get("image"));
        }
        if (cap.get("base_url_override") != null) {
            map.put("base_url_override", cap.get("base_url_override"));
        }
        if (cap.get("endpoint") != null) {
            map.put("endpoint", cap.get("endpoint"));
        }
        if (cap.get("poll_endpoint") != null) {
            map.put("poll_endpoint", cap.get("poll_endpoint"));
        }
        if (cap.get("content_endpoint") != null) {
            map.put("content_endpoint", cap.get("content_endpoint"));
        }
        if (cap.get("realtime_endpoint") != null) {
            map.put("realtime_endpoint", cap.get("realtime_endpoint"));
        }
        map.put("allow_cross_origin_credentials", cap.get("allow_cross_origin_credentials") != null
                && (boolean) cap.get("allow_cross_origin_credentials"));
        map.put("provider_params", cap.get("provider_params"));
        if (cap.get("context_limit") != null) {
            map.put("context_limit", cap.get("context_limit"));
        }
        // 最近一次健康探测结果，包括状态、延迟和错误信息
        if (cap.get("health") != null) {
            map.put("health", cap.get("health"));
        }
        if (cap.get("health_checked_at") != null) {
            map.put("health_checked_at", cap.get("health_checked_at"));
        }
        map.put("created_at", cap.get("created_at"));
        map.put("updated_at", cap.get("updated_at"));
        return map;
    }
}
