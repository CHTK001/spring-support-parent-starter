package com.chua.starter.common.support.api.policy;

import org.springframework.context.ApplicationEvent;

import java.time.Instant;

/**
 * 策略变更事件：每次 save/delete/文件重载后发布，供审计落盘、监控告警与前端回放订阅。
 *
 * <p>{@code valueSummary} 与审计同口径（密钥掩码、超长截断）；
 * {@code traceId} 为 PolicyTraceContext 串联标识，同一请求内的多键变更共用一个。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class PolicyChangeEvent extends ApplicationEvent {

    private final String module;
    private final String configKey;
    private final String action;
    private final String valueSummary;
    private final boolean applied;
    private final boolean requiresRestart;
    private final String traceId;
    private final Instant at;

    /**
     * 构造。
     *
     * @param source         事件源（PolicyCenter 实例）
     * @param module         模块键
     * @param configKey      配置键名
     * @param action         动作（save / delete / reload）
     * @param valueSummary   值摘要（密钥掩码）
     * @param applied        是否已应用到运行时
     * @param requiresRestart 是否需要重启
     * @param traceId        串联标识
     */
    public PolicyChangeEvent(Object source, String module, String configKey, String action,
                             String valueSummary, boolean applied, boolean requiresRestart,
                             String traceId) {
        super(source);
        this.module = module;
        this.configKey = configKey;
        this.action = action;
        this.valueSummary = valueSummary == null ? "" : valueSummary;
        this.applied = applied;
        this.requiresRestart = requiresRestart;
        this.traceId = traceId == null ? "" : traceId;
        this.at = Instant.now();
    }

    public String getModule() {
        return module;
    }

    public String getConfigKey() {
        return configKey;
    }

    public String getAction() {
        return action;
    }

    public String getValueSummary() {
        return valueSummary;
    }

    public boolean isApplied() {
        return applied;
    }

    public boolean isRequiresRestart() {
        return requiresRestart;
    }

    public String getTraceId() {
        return traceId;
    }

    public Instant getAt() {
        return at;
    }
}
