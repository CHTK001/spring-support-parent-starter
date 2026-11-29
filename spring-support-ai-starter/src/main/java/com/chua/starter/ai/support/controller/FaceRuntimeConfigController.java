package com.chua.starter.ai.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.ai.support.configuration.face.FaceClientManager;
import com.chua.starter.ai.support.util.AiUserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 本人配置的运行期解析结果。登录用户只读取自己的配置，不暴露全局管理能力。
 *
 * @author CH
 * @since 4.0.0.51
 */
@RestController
@RequiredArgsConstructor
public class FaceRuntimeConfigController {

    /** 按当前账号解析人脸配置的管理器。 */
    private final FaceClientManager manager;

    /**
     * 查询建库实际采用的特征维度。
     *
     * @return 本人配置的维度解析结果
     */
    @GetMapping("/v2/face/runtime-config")
    public ReturnResult<Map<String, Object>> dimensionConfig() {
        AiUserContext.requireUserId();
        return ReturnResult.ok(manager.dimensionConfig());
    }
}
