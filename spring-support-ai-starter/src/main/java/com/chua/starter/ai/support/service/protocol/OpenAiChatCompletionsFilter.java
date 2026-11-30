package com.chua.starter.ai.support.service.protocol;

import com.chua.starter.ai.support.entity.SysAiServiceInstance;

/**
 * OpenAI Chat Completions 协议过滤器。
 *
 * <p>承载 {@code /v1/chat/completions} 与 {@code /v1/models}；后者同时服务 OpenAI 客户端
 * 与 Claude Code 的网关模型发现（按 {@code anthropic-version} 请求头切换响应结构）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class OpenAiChatCompletionsFilter extends AbstractServiceInstanceFilter {

    /**
     * 创建 OpenAI Chat Completions 过滤器。
     *
     * @param gateway  协议网关，不能为 null
     * @param instance 服务实例配置，不能为 null
     */
    public OpenAiChatCompletionsFilter(ServiceInstanceGateway gateway, SysAiServiceInstance instance) {
        super(gateway, instance);
        route("/v1/chat/completions", (req, resp) -> gateway.handleOpenAiChat(instance, req, resp));
        route("/v1/models", (req, resp) -> gateway.handleOpenAiModels(instance, req, resp));
        route("/v1/models/**", (req, resp) -> gateway.handleOpenAiModels(instance, req, resp));
    }

    /**
     * OpenAI 协议开关打开时生效。
     *
     * @return true 表示实例已启用 OpenAI 协议
     */
    @Override
    public boolean isEnabled() {
        return super.isEnabled() && enabled(instance.getOpenaiEnabled());
    }
}
