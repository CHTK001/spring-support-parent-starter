package com.chua.starter.ai.support.service.protocol;

import com.chua.starter.ai.support.entity.SysAiServiceInstance;

/**
 * System One 决策协议过滤器。
 *
 * <p>承载 {@code POST /v1/systemone}。System One 与 OpenAI 兼容结构不同：请求体包含
 * {@code model} / {@code system} / {@code state} / {@code questions}，答案按问题名分拣。
 * 该协议不单独设实例开关，实例启用即可用；模型范围与配额仍按 AppKey 判定。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class SystemOneProtocolFilter extends AbstractServiceInstanceFilter {

    /**
     * 创建 System One 协议过滤器。
     *
     * @param gateway  协议网关，不能为 null
     * @param instance 服务实例配置，不能为 null
     */
    public SystemOneProtocolFilter(ServiceInstanceGateway gateway, SysAiServiceInstance instance) {
        super(gateway, instance);
        route("/v1/systemone", (req, resp) -> gateway.handleSystemOne(instance, req, resp));
    }
}
