package com.chua.starter.ai.support.service.protocol;

import com.chua.common.support.network.server.request.ServerRequest;
import com.chua.common.support.network.server.response.ServerResponse;
import com.chua.starter.ai.support.entity.SysAiServiceInstance;

import java.io.IOException;

/**
 * 服务实例对外协议网关契约。
 *
 * <p>协议过滤器只负责「路径 → 协议」的识别，鉴权、模型范围校验、协议转换、
 * 流式回写与访问日志统一由实现方完成，过滤器不持有任何业务规则。</p>
 *
 * <p>方法参数直接使用框架的 {@link ServerRequest} / {@link ServerResponse}，
 * 避免把框架交换对象暴露到协议层之外；实现方自行包装内部交换视图。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface ServiceInstanceGateway {

    /**
     * 处理 OpenAI Chat Completions 请求。
     *
     * @param instance 服务实例配置，不能为 null
     * @param request  框架请求对象，不能为 null
     * @param response 框架响应对象，不能为 null
     * @throws IOException 读取请求体或回写响应失败时抛出
     */
    void handleOpenAiChat(SysAiServiceInstance instance, ServerRequest request, ServerResponse response)
            throws IOException;

    /**
     * 处理 OpenAI / Anthropic 模型目录请求。
     *
     * <p>同一路径按 {@code anthropic-version} 请求头切换响应结构：Claude Code 的网关模型发现
     * 读取 Anthropic 形状，其余客户端读取 OpenAI 形状。</p>
     *
     * @param instance 服务实例配置，不能为 null
     * @param request  框架请求对象，不能为 null
     * @param response 框架响应对象，不能为 null
     * @throws IOException 回写响应失败时抛出
     */
    void handleOpenAiModels(SysAiServiceInstance instance, ServerRequest request, ServerResponse response)
            throws IOException;

    /**
     * 处理 OpenAI Responses 请求。
     *
     * @param instance 服务实例配置，不能为 null
     * @param request  框架请求对象，不能为 null
     * @param response 框架响应对象，不能为 null
     * @throws IOException 读取请求体或回写响应失败时抛出
     */
    void handleOpenAiResponses(SysAiServiceInstance instance, ServerRequest request, ServerResponse response)
            throws IOException;

    /**
     * 处理 Anthropic Messages 请求。
     *
     * @param instance 服务实例配置，不能为 null
     * @param request  框架请求对象，不能为 null
     * @param response 框架响应对象，不能为 null
     * @throws IOException 读取请求体或回写响应失败时抛出
     */
    void handleCcMessages(SysAiServiceInstance instance, ServerRequest request, ServerResponse response)
            throws IOException;

    /**
     * 处理 Anthropic count_tokens 请求。
     *
     * @param instance 服务实例配置，不能为 null
     * @param request  框架请求对象，不能为 null
     * @param response 框架响应对象，不能为 null
     * @throws IOException 读取请求体或回写响应失败时抛出
     */
    void handleCcCountTokens(SysAiServiceInstance instance, ServerRequest request, ServerResponse response)
            throws IOException;

    /**
     * 处理 Gemini 模型列表、生成、流式生成与 countTokens 请求。
     *
     * @param instance 服务实例配置，不能为 null
     * @param request  框架请求对象，不能为 null
     * @param response 框架响应对象，不能为 null
     * @throws IOException 读取请求体或回写响应失败时抛出
     */
    void handleGemini(SysAiServiceInstance instance, ServerRequest request, ServerResponse response)
            throws IOException;

    /**
     * 处理 System One 决策请求。
     *
     * @param instance 服务实例配置，不能为 null
     * @param request  框架请求对象，不能为 null
     * @param response 框架响应对象，不能为 null
     * @throws IOException 读取请求体或回写响应失败时抛出
     */
    void handleSystemOne(SysAiServiceInstance instance, ServerRequest request, ServerResponse response)
            throws IOException;
}
