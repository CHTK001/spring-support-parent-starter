package com.chua.starter.ai.support.service.protocol;

import com.chua.starter.ai.support.entity.SysAiServiceInstance;

/**
 * Gemini 原生协议过滤器。
 *
 * <p>承载 {@code /v1beta/models} 与 {@code /v1beta/models/**}。Ant 模式中 {@code **}
 * 不匹配裸路径本身，因此模型列表接口必须单独注册；生成、流式生成与 countTokens
 * 都落在 {@code /v1beta/models/**} 前缀下。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class GeminiProtocolFilter extends AbstractServiceInstanceFilter {

    /**
     * 创建 Gemini 协议过滤器。
     *
     * @param gateway  协议网关，不能为 null
     * @param instance 服务实例配置，不能为 null
     */
    public GeminiProtocolFilter(ServiceInstanceGateway gateway, SysAiServiceInstance instance) {
        super(gateway, instance);
        route("/v1beta/models/**", (req, resp) -> gateway.handleGemini(instance, req, resp));
        route("/v1beta/models", (req, resp) -> gateway.handleGemini(instance, req, resp));
    }

    /**
     * Gemini 协议开关打开时生效。
     *
     * @return true 表示实例已启用 Gemini 协议
     */
    @Override
    public boolean isEnabled() {
        return super.isEnabled() && enabled(instance.getGeminiEnabled());
    }
}
