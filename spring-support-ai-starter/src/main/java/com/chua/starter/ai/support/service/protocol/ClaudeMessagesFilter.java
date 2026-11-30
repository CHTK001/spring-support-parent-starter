package com.chua.starter.ai.support.service.protocol;

import com.chua.starter.ai.support.entity.SysAiServiceInstance;

/**
 * Anthropic Messages 协议过滤器。
 *
 * <p>承载 {@code /v1/messages} 与 {@code /v1/messages/count_tokens}。两条路径按精确键注册，
 * 框架按精确匹配优先，{@code messages} 不会遮蔽 {@code count_tokens}。查询串（例如
 * Claude Code 的 {@code ?beta=true}）由框架路径解析剥离，不参与匹配。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class ClaudeMessagesFilter extends AbstractServiceInstanceFilter {

    /**
     * 创建 Anthropic Messages 过滤器。
     *
     * @param gateway  协议网关，不能为 null
     * @param instance 服务实例配置，不能为 null
     */
    public ClaudeMessagesFilter(ServiceInstanceGateway gateway, SysAiServiceInstance instance) {
        super(gateway, instance);
        route("/v1/messages/count_tokens", (req, resp) -> gateway.handleCcCountTokens(instance, req, resp));
        route("/v1/messages", (req, resp) -> gateway.handleCcMessages(instance, req, resp));
        // Claude Code 的网关模型发现走 /v1/models（anthropic-version 头），
        // 纯 CC 实例也必须能回答；OpenAI 实例同时注册时由先命中的过滤器处理，行为一致。
        route("/v1/models", (req, resp) -> gateway.handleOpenAiModels(instance, req, resp));
        route("/v1/models/**", (req, resp) -> gateway.handleOpenAiModels(instance, req, resp));
    }

    /**
     * Claude Code 协议开关打开时生效。
     *
     * @return true 表示实例已启用 Claude Code 协议
     */
    @Override
    public boolean isEnabled() {
        return super.isEnabled() && enabled(instance.getCcEnabled());
    }
}
