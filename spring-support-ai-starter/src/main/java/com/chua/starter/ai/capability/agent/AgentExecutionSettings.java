package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.Agent;
import com.chua.common.support.ai.agent.AgentCompressionConfig;
import com.chua.common.support.ai.agent.AgentDecisionConfig;
import com.chua.common.support.ai.agent.AgentMode;
import com.chua.common.support.ai.agent.AgentRetryConfig;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Agent 独立执行配置；只解析 AI 自有策略，不参与模型渠道与凭据装配。
 *
 * @param runtimeProvider 可选运行时 SPI，空值继承平台选择
 * @param decision 决策客户端选择与通用行为
 * @param mode 显式编排模式，null 表示按委派开关选择
 * @param shellTool 是否允许命令工具
 * @param planMaxTask 规划任务上限，0 表示运行时默认
 * @param retry 重试设置
 * @param compression 压缩设置
 * @author CH
 */
public record AgentExecutionSettings(String runtimeProvider, DecisionSettings decision, AgentMode mode,
                                     boolean shellTool, int planMaxTask, RetrySettings retry,
                                     CompressionSettings compression) {

    /** 未显式接管执行行为的配置。 */
    public static final AgentExecutionSettings DEFAULT = from(Map.of());

    /**
     * 决策配置的渠道身份与通用契约。
     * @param providerId 渠道标识
     * @param model 可选模型覆盖
     * @param config 通用决策行为
     */
    public record DecisionSettings(String providerId, String model, AgentDecisionConfig config) {
        /** @return API 使用的稳定字段视图 */
        public Map<String, Object> view() {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("enabled", config.enabled());
            result.put("provider_id", providerId);
            result.put("model", model);
            result.put("risk_assessment", config.riskAssessment());
            result.put("decision_tool", config.decisionTool());
            result.put("auto_approve_high_risk", config.autoApproveHighRisk());
            result.put("minimum_confidence", config.minimumConfidence());
            return result;
        }
    }

    /**
     * 可序列化重试设置。
     * @param maxRetries 重试次数
     * @param baseDelayMillis 基础等待
     * @param maxDelayMillis 最长等待
     * @param backoff 退避策略
     */
    public record RetrySettings(int maxRetries, long baseDelayMillis, long maxDelayMillis,
                                AgentRetryConfig.BackoffStrategy backoff) {
        /** @return 独立运行时配置 */
        public AgentRetryConfig config() {
            return AgentRetryConfig.builder().maxRetries(maxRetries).baseDelayMillis(baseDelayMillis)
                    .maxDelayMillis(maxDelayMillis).backoffStrategy(backoff).build();
        }
        /** @return API 字段视图 */
        public Map<String, Object> view() {
            return Map.of("max_retries", maxRetries, "base_delay_millis", baseDelayMillis,
                    "max_delay_millis", maxDelayMillis, "backoff", backoff.name());
        }
    }

    /**
     * 可序列化上下文压缩设置。
     * @param enabled 是否压缩
     * @param threshold 压缩触发消息数
     * @param deviation 偏差纠正轮数
     * @param retain 保留消息数
     */
    public record CompressionSettings(boolean enabled, int threshold, int deviation, int retain) {
        /** @return 独立运行时配置 */
        public AgentCompressionConfig config() {
            return AgentCompressionConfig.builder().enabled(enabled).contextCompressionThreshold(threshold)
                    .contextDeviationThreshold(deviation).retainMessages(retain).build();
        }
        /** @return API 字段视图 */
        public Map<String, Object> view() {
            return Map.of("enabled", enabled, "context_compression_threshold", threshold,
                    "context_deviation_threshold", deviation, "retain_messages", retain);
        }
    }

    /**
     * 严格解析策略，不用类型转换静默修正错误配置。
     * @param strategy 已保存或待保存策略
     * @return 执行配置
     */
    public static AgentExecutionSettings from(Map<String, Object> strategy) {
        Map<String, Object> source = strategy == null ? Map.of() : strategy;
        Map<String, Object> decisions = object(source, "decision");
        boolean enabled = bool(decisions, "enabled", false);
        String provider = text(decisions, "provider_id");
        if (enabled && provider == null) {
            throw new IllegalArgumentException("启用 AI 决策前请选择决策渠道");
        }
        AgentDecisionConfig decisionConfig = new AgentDecisionConfig(enabled,
                bool(decisions, "risk_assessment", true), bool(decisions, "decision_tool", false),
                bool(decisions, "auto_approve_high_risk", false), decimal(decisions, "minimum_confidence", 0.8d));
        if (enabled && !decisionConfig.riskAssessment() && !decisionConfig.decisionTool()) {
            throw new IllegalArgumentException("启用 AI 决策后至少选择风险裁决或决策工具");
        }
        Map<String, Object> retry = object(source, "retry");
        long baseDelay = integer(retry, "base_delay_millis", 1000L);
        long maxDelay = integer(retry, "max_delay_millis", 30000L);
        if (maxDelay < baseDelay) {
            throw new IllegalArgumentException("重试最长等待不能小于基础等待");
        }
        String backoff = text(retry, "backoff");
        AgentRetryConfig.BackoffStrategy backoffStrategy = backoff == null
                ? AgentRetryConfig.BackoffStrategy.EXPONENTIAL
                : AgentRetryConfig.BackoffStrategy.valueOf(backoff.toUpperCase(Locale.ROOT));
        Map<String, Object> compression = object(source, "compression");
        int threshold = intValue(compression, "context_compression_threshold", 12);
        int deviation = intValue(compression, "context_deviation_threshold", 6);
        int retain = intValue(compression, "retain_messages", 6);
        if (threshold < 2 || deviation < 1 || retain >= threshold) {
            throw new IllegalArgumentException("压缩阈值至少为 2、纠正轮数至少为 1，保留消息数必须小于压缩阈值");
        }
        String mode = text(source, "mode");
        return new AgentExecutionSettings(text(source, "runtime_provider"),
                new DecisionSettings(provider, text(decisions, "model"), decisionConfig),
                mode == null ? null : AgentMode.valueOf(mode.toUpperCase(Locale.ROOT)),
                bool(source, "shell_tool", true), intValue(source, "plan_max_task", 0),
                new RetrySettings(intValue(retry, "max_retries", 0), baseDelay, maxDelay, backoffStrategy),
                new CompressionSettings(bool(compression, "enabled", false), threshold, deviation, retain));
    }

    /**
     * 本轮执行配置对运行时实现的硬性能力要求。
     *
     * <p>与 {@link #validateCapabilities} 共用同一套规则：键为能力标识、值为中文说明，
     * 创建前用于能力路由、创建后用于兜底校验，避免两处判断漂移。</p>
     *
     * @param effectiveMode 本轮模式
     * @return 能力标识到说明的有序映射
     */
    public Map<String, String> requiredFeatures(AgentMode effectiveMode) {
        Map<String, String> required = new LinkedHashMap<>();
        required.put("mode:" + effectiveMode.name(), "编排模式 " + effectiveMode);
        if (!shellTool) {
            required.put("shell-control", "关闭命令工具");
        }
        if (planMaxTask > 0) {
            required.put("planning", "规划工具");
            required.put("plan-task-limit", "规划任务上限");
        }
        if (retry.maxRetries() > 0) {
            required.put("retry", "失败重试");
        }
        if (compression.enabled()) {
            required.put("compression", "上下文压缩");
        }
        if (decision.config().enabled()) {
            if (decision.config().riskAssessment()) {
                required.put("decision-risk", "AI 风险决策");
            }
            if (decision.config().decisionTool()) {
                required.put("decision-tool", "AI 决策工具");
            }
        }
        return required;
    }

    /**
     * 对实际实现校验显式能力，无法表达的配置拒绝执行。
     * @param agent 已选择运行时
     * @param effectiveMode 本轮模式
     */
    public void validateCapabilities(Agent agent, AgentMode effectiveMode) {
        Set<String> features = agent.supportedFeatures();
        for (Map.Entry<String, String> entry : requiredFeatures(effectiveMode).entrySet()) {
            require(features, entry.getKey(), entry.getValue());
        }
    }

    /**
     * 应用与渠道无关的执行配置。
     *
     * <p>原生只读运行时（如 Codex / Claude CLI）没有宿主机命令工具，其原生沙箱已限定为只读；
     * 平台默认的 {@code shell_tool=true} 不应因此中断会话，显式关闭仍下发。</p>
     *
     * @param agent 运行时
     */
    public void apply(Agent agent) {
        if (!shellTool || !agent.supportedFeatures().contains("native-read-only")) {
            agent.shellTool(shellTool);
        }
        if (planMaxTask > 0) {
            agent.planMaxTask(planMaxTask);
        }
        if (agent.supportedFeatures().contains("retry")) {
            agent.retryConfig(retry.config());
        }
        if (agent.supportedFeatures().contains("compression")) {
            agent.compressionConfig(compression.config());
        }
        agent.decisionConfig(decision.config());
    }

    /** @param features 已声明能力 @param feature 所需能力 @param label 中文说明 */
    private static void require(Set<String> features, String feature, String label) {
        if (!features.contains(feature)) {
            throw new IllegalArgumentException("所选 Agent 运行时不支持" + label);
        }
    }

    /** @param source 对象 @param key 字段 @return 子对象 */
    private static Map<String, Object> object(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException(key + " 必须为对象");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((field, item) -> result.put(String.valueOf(field), item));
        return result;
    }

    /** @param source 对象 @param key 字段 @return 文本或 null */
    private static String text(Map<String, Object> source, String key) {
        Object value = source.get(key);
        if (value == null) {
            return null;
        }
        if (!(value instanceof String text)) {
            throw new IllegalArgumentException(key + " 必须为文本");
        }
        return text.isBlank() ? null : text.trim();
    }

    /** @param source 对象 @param key 字段 @param fallback 缺省值 @return 布尔值 */
    private static boolean bool(Map<String, Object> source, String key, boolean fallback) {
        Object value = source.get(key);
        if (value == null) {
            return fallback;
        }
        if (value instanceof Boolean flag) {
            return flag;
        }
        throw new IllegalArgumentException(key + " 必须为布尔值");
    }

    /** @param source 对象 @param key 字段 @param fallback 缺省值 @return 精确非负整数 */
    private static long integer(Map<String, Object> source, String key, long fallback) {
        Object value = source.get(key);
        if (value == null) {
            return fallback;
        }
        try {
            if (!(value instanceof Number) && !(value instanceof String)) {
                throw new NumberFormatException();
            }
            long result = new BigDecimal(value.toString()).longValueExact();
            if (result < 0) {
                throw new NumberFormatException();
            }
            return result;
        } catch (ArithmeticException | NumberFormatException failure) {
            throw new IllegalArgumentException(key + " 必须为非负整数", failure);
        }
    }

    /** @param source 对象 @param key 字段 @param fallback 缺省值 @return 非负 int */
    private static int intValue(Map<String, Object> source, String key, int fallback) {
        long value = integer(source, key, fallback);
        if (value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(key + " 超出 int 范围");
        }
        return (int) value;
    }

    /** @param source 对象 @param key 字段 @param fallback 缺省值 @return 有限小数 */
    private static double decimal(Map<String, Object> source, String key, double fallback) {
        Object value = source.get(key);
        if (value == null) {
            return fallback;
        }
        if (!(value instanceof Number number) || !Double.isFinite(number.doubleValue())) {
            throw new IllegalArgumentException(key + " 必须为有限小数");
        }
        return number.doubleValue();
    }
}
