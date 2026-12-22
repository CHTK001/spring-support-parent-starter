package com.chua.starter.ai.capability.agent;

import com.chua.starter.ai.capability.model.EffectiveChatModelResolver;
import com.chua.starter.ai.capability.setting.GlobalSettingReader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import com.chua.starter.ai.capability.setting.provider.AgentGlobalSettingProvider;

/**
 * 按问题复杂度选择简单模型或复杂模型。
 *
 * <p>只在「调用方没有显式选择模型」或「显式选择就是平台默认模型」时接管：用户在下拉里
 * 点过具体模型，一律以用户选择为准，不做覆盖。配置来自 {@code agent} 分组的三项：
 * 开关、简单模型、复杂模型；任一缺失即不启用。</p>
 *
 * <p>判定是纯函数（{@link #isComplex}）：图片、工具、代码块、长文本与推理类关键词
 * 走复杂模型，其余走简单模型。选中的模型必须存在于模型管理且启用，否则保持原模型并
 * 记一条 WARN —— 复杂度路由是优化项，不能因为它让会话失败。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RequiredArgsConstructor
public class QueryComplexityRouter {

    /**
     * 判定为复杂问题的关键词：命中任一即走复杂模型。
     */
    private static final String[] COMPLEX_KEYWORDS = {
            "分析", "设计", "架构", "重构", "算法", "推导", "证明", "调试", "排查", "定位",
            "优化", "对比", "方案", "论文", "实现", "代码", "为什么", "原理", "评测"
    };

    /**
     * 提示词达到该长度视为复杂问题。
     */
    private static final int COMPLEX_PROMPT_LENGTH = 200;

    /**
     * 历史消息达到该条数视为复杂上下文。
     */
    private static final int COMPLEX_MESSAGE_COUNT = 8;

    /**
     * 全局设置读取。
     */
    private final GlobalSettingReader settings;

    /**
     * 平台默认模型与可用性判断。
     */
    private final EffectiveChatModelResolver models;

    /**
     * 复杂度路由结果。
     *
     * @param providerId 选中的供应商 ID，可能为空
     * @param model      选中的模型名
     * @param complex    是否判为复杂问题
     */
    public record Selection(String providerId, String model, boolean complex) {
    }

    /**
     * 计算本轮应使用的模型。
     *
     * @param requestedModel 调用方请求的模型（可能带 {@code providerId:} 前缀）
     * @param prompt         用户本轮输入
     * @param messages       历史消息
     * @param hasTools       是否携带工具定义
     * @param hasImages      是否携带图片
     * @return 需要改写的选择；{@code null} 表示保持原模型
     */
    public Selection route(String requestedModel, String prompt, List<Map<String, Object>> messages,
                           boolean hasTools, boolean hasImages) {
        if (settings == null || models == null) {
            return null;
        }
        if (!settings.getBool(AgentGlobalSettingProvider.GROUP,
                AgentGlobalSettingProvider.FIELD_COMPLEXITY_ROUTING, false)) {
            return null;
        }
        String simple = text(settings.getStr(AgentGlobalSettingProvider.GROUP,
                AgentGlobalSettingProvider.FIELD_SIMPLE_MODEL));
        String complex = text(settings.getStr(AgentGlobalSettingProvider.GROUP,
                AgentGlobalSettingProvider.FIELD_COMPLEX_MODEL));
        if (simple == null || complex == null || simple.equals(complex)) {
            return null;
        }
        String requested = text(requestedModel);
        if (requested != null && !isPlatformDefault(requested)) {
            return null;
        }
        boolean complexQuery = isComplex(prompt, messages, hasTools, hasImages);
        String chosen = complexQuery ? complex : simple;
        if (chosen.equals(requested)) {
            return null;
        }
        if (!models.isAvailable(chosen)) {
            log.warn("[AiChat] 复杂度路由模型不可用，沿用请求模型 {}: {}", chosen, requested);
            return null;
        }
        int colon = chosen.indexOf(':');
        if (colon > 0) {
            return new Selection(chosen.substring(0, colon).trim(),
                    chosen.substring(colon + 1).trim(), complexQuery);
        }
        return new Selection(null, chosen, complexQuery);
    }

    /**
     * 判断问题是否复杂。
     *
     * @param prompt   用户输入
     * @param messages 历史消息
     * @param hasTools 是否携带工具
     * @param hasImages 是否携带图片
     * @return 复杂返回 {@code true}
     */
    static boolean isComplex(String prompt, List<Map<String, Object>> messages,
                             boolean hasTools, boolean hasImages) {
        if (hasImages || hasTools) {
            return true;
        }
        if (messages != null && messages.size() >= COMPLEX_MESSAGE_COUNT) {
            return true;
        }
        String text = prompt == null ? "" : prompt.trim();
        if (text.length() >= COMPLEX_PROMPT_LENGTH) {
            return true;
        }
        if (text.contains("```")) {
            return true;
        }
        for (String keyword : COMPLEX_KEYWORDS) {
            if (text.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 请求模型是否就是平台默认模型（等于默认值时视为“未显式选择”）。
     *
     * @param requested 请求模型
     * @return 是默认模型返回 {@code true}
     */
    private boolean isPlatformDefault(String requested) {
        try {
            String current = text(models.resolve(null));
            return current != null && current.equals(requested);
        } catch (Exception e) {
            log.debug("[AiChat] 读取平台默认模型失败: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 去空白，空串归一为 {@code null}。
     *
     * @param value 原值
     * @return 归一后的值
     */
    private static String text(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
