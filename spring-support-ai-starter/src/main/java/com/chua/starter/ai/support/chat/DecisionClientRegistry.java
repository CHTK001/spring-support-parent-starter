package com.chua.starter.ai.support.chat;

import com.chua.common.support.ai.chat.DecisionsClient;
import com.chua.starter.account.channel.service.AccountChannelDecisionClientService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * AI 决策消费入口，渠道可用性、协议和凭据均由账号模块提供。
 * @author CH
 */
@Service
@RequiredArgsConstructor
public class DecisionClientRegistry {
    /** 渠道供给契约。 */
    private final AccountChannelDecisionClientService clients;

    /** @return 当前可用决策渠道 */
    public List<Map<String, Object>> candidates() {
        return clients.candidates();
    }

    /** @param providerId 渠道 @return 独立客户端或 null */
    public DecisionsClient client(String providerId) {
        return clients.client(providerId);
    }

    /** @param providerId 渠道 @param model 可选模型 @return 独立客户端或 null */
    public DecisionsClient client(String providerId, String model) {
        return clients.client(providerId, model);
    }

    /** @param platform 平台 @return 是否声明决策协议 */
    public static boolean isDecisionPlatform(String platform) {
        return AccountChannelDecisionClientService.isDecisionPlatform(platform);
    }
}
