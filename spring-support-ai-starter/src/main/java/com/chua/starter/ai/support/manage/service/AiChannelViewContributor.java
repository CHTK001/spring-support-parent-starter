package com.chua.starter.ai.support.manage.service;

import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.support.AccountChannelPlatforms;
import com.chua.starter.account.channel.view.AccountChannelViewContributor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 为本地推理渠道补充 AI 运行时实际使用的模型根目录。
 * @author CH
 */
@Component
@RequiredArgsConstructor
public class AiChannelViewContributor implements AccountChannelViewContributor {

    /** 与模型路径解析共用的目录边界。 */
    private final OnnxExternalDirectoryService onnxExternalDirectoryService;

    @Override
    public void contribute(SysAccountChannel provider, Map<String, Object> response) {
        if (AccountChannelPlatforms.isOnnxRow(provider)) {
            response.put("model_root", onnxExternalDirectoryService.displayModelRoot());
        }
    }
}
