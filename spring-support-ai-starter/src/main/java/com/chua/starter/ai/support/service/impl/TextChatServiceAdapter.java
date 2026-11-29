package com.chua.starter.ai.support.service.impl;

import com.chua.starter.ai.support.configuration.client.EffectiveChatModelResolver;
import com.chua.starter.ai.support.model.AiChatRequest;
import com.chua.starter.ai.support.model.AiChatResult;
import com.chua.starter.ai.support.model.AiClientProbe;
import com.chua.starter.ai.support.service.AiChatFacadeService;
import com.chua.starter.common.support.ai.TextChatService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * 将共享文本对话契约适配到现有模型解析器与对话门面，不另建路由或调用实现。
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TextChatServiceAdapter implements TextChatService {

    /** 统一对话门面。 */
    private final AiChatFacadeService chatFacade;

    /** 当前生效的模型解析器。 */
    private final ObjectProvider<EffectiveChatModelResolver> modelResolverProvider;

    @Override
    public Status probe(String model) {
        AiClientProbe probe = chatFacade.probeChatClient(resolveModel(model));
        return new Status(probe.available(), probe.model(), probe.reason());
    }

    @Override
    public Result generate(Request request) {
        AiChatRequest chat = new AiChatRequest();
        chat.setPrompt(request.prompt());
        chat.setSystemPrompt(request.systemPrompt());
        chat.setCallType(request.callType());
        chat.setStream(Boolean.FALSE);
        String model = resolveModel(request.model());
        if (model != null && !model.isBlank()) {
            chat.setModel(model);
        }
        AiChatResult result = chatFacade.callForResult(chat);
        return new Result(result.success(), result.text(), result.model(), result.errorMessage());
    }

    /**
     * 显式模型原样传递；默认模型沿用统一解析链，失败时由对话门面继续原有兜底。
     *
     * @param model 调用方指定的模型
     * @return 模型名称，未解析到时为空
     */
    private String resolveModel(String model) {
        if (model != null && !model.isBlank()) {
            return model;
        }
        EffectiveChatModelResolver resolver = modelResolverProvider.getIfAvailable();
        if (resolver == null) {
            return null;
        }
        try {
            return resolver.resolve(null);
        } catch (Exception e) {
            log.warn("[TextChat] 解析默认对话模型失败: {}", e.getMessage());
            return null;
        }
    }
}
