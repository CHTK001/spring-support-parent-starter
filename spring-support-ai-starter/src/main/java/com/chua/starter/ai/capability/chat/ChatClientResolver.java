package com.chua.starter.ai.capability.chat;

import com.chua.common.support.ai.chat.ChatClient;

/**
 * 模型 → 对话客户端解析契约（能力侧只声明意图，渠道台账与凭据在业务侧实现）。
 *
 * <p>能力模块（RAG、纸面解析、输入优化等）需要「给定模型名，拿到可调用的客户端」，
 * 但渠道台账（{@code sys_account_channel*}）、凭据解密、并发准入与路由组都属于 AI 业务，
 * 不能下沉到能力模块。因此能力侧只依赖本接口，实现由 api 的 AI 业务模块提供：</p>
 *
 * <pre>{@code
 * ChatClient client = resolver.resolveByModel("glm-4-flash");
 * if (client == null) {
 *     // 渠道里没有启用该模型：能力侧必须报「不可用」而不是拿默认客户端乱发请求
 * }
 * }</pre>
 *
 * <p>实现方必须保证返回值已经带好鉴权、并发准入与用量记录（与主对话链路一致）；
 * 未命中或未启用时返回 {@code null}，不要抛异常、也不要回落无鉴权客户端。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface ChatClientResolver {

    /**
     * 按模型名解析可调用的对话客户端。
     *
     * @param modelId 模型名（渠道台账里的 model，可为「provider:model」形式）
     * @return 已就绪的客户端；模型未登记、未启用或凭据不可用时返回 {@code null}
     */
    ChatClient resolveByModel(String modelId);

    /**
     * 判断模型是否在渠道台账中启用。
     *
     * <p>供能力侧在「调用前」给出可读的不可用原因，而不必先构造客户端。
     * 查询失败时由实现方抛出异常，调用方可自行决定降级方向（放行或拒绝）。</p>
     *
     * @param modelId 模型名
     * @return 已启用返回 true
     */
    boolean isModelEnabled(String modelId);

    /**
     * 查询模型所属供应商信息（用于错误提示与审计，不含凭据）。
     *
     * @param modelId 模型名
     * @return 供应商信息；模型不存在时返回 {@code null}
     */
    ProviderRef providerOf(String modelId);

    /**
     * 供应商引用（脱敏后的展示信息）。
     *
     * @param providerId   供应商标识
     * @param providerName 供应商显示名
     * @param platform     平台标识（决定用哪个协议实现/嵌入引擎）
     * @param enabled      供应商是否启用
     * @param baseUrl      脱敏后的地址，可为空
     */
    record ProviderRef(String providerId, String providerName, String platform,
                       boolean enabled, String baseUrl) {
    }
}
