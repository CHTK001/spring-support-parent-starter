package com.chua.starter.ai.support.service.protocol;

import com.chua.starter.ai.support.entity.SysAiServiceInstance;

/**
 * OpenAI Responses 协议过滤器。
 *
 * <p>承载 {@code POST /v1/responses} 与 {@code POST /responses}（客户端 base_url 已带
 * {@code /v1} 时不会再重复拼接）。Codex CLI 的 {@code wire_api = "responses"} 走这条链路。</p>
 *
 * <p>协议开关跟随实例的 OpenAI 开关：Responses 与 Chat Completions 同属 OpenAI 协议族，
 * 打开 OpenAI 即同时开放两个端点。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class OpenAiResponsesFilter extends AbstractServiceInstanceFilter {

    /**
     * 创建 OpenAI Responses 过滤器。
     *
     * @param gateway  协议网关，不能为 null
     * @param instance 服务实例配置，不能为 null
     */
    public OpenAiResponsesFilter(ServiceInstanceGateway gateway, SysAiServiceInstance instance) {
        super(gateway, instance);
        route("/v1/responses", (req, resp) -> gateway.handleOpenAiResponses(instance, req, resp));
        route("/responses", (req, resp) -> gateway.handleOpenAiResponses(instance, req, resp));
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
