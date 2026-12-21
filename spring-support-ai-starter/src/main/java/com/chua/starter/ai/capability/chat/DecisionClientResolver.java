package com.chua.starter.ai.capability.chat;

import com.chua.common.support.ai.chat.DecisionsClient;

/**
 * 决策客户端解析契约：能力模块按「渠道 + 模型」获取决策客户端。
 *
 * <p>实现由 api 业务侧提供（委托渠道台账与决策协议凭据）；取不到可用渠道或模型时返回 {@code null}，
 * 由调用方按「决策渠道或模型不可用」处理。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface DecisionClientResolver {

    /**
     * 解析指定渠道与模型对应的决策客户端。
     *
     * @param providerId 渠道标识
     * @param model      可选模型名
     * @return 决策客户端；不可用时返回 {@code null}
     */
    DecisionsClient client(String providerId, String model);
}
