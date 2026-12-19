package com.chua.starter.ai.capability.model;

import java.util.List;

/**
 * 推理模型目录访问端口（对应推理引擎的 {@code ModelRegistry}）。
 *
 * <p>能力模块（{@code ExternalModelSupport}、{@code OnnxModelParamService}）只依赖本契约做
 * 外部目录绑定、模型发现与硬件建议查询；底层静态注册表由 api 业务侧适配器桥接，
 * 避免能力模块编译依赖推理引擎 starter。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface ModelRegistryAccess {

    /**
     * 判断配置值是否指向一个已存在的服务器目录。
     *
     * @param value 配置值
     * @return 是已存在目录时返回 true
     */
    boolean isExistingDirectory(String value);

    /**
     * 判断模型是否已注册。
     *
     * @param modelId 模型标识
     * @return 已注册返回 true
     */
    boolean isRegistered(String modelId);

    /**
     * 把外部目录按同族模板模型动态注册为可运行模型。
     *
     * @param dirPath        外部模型目录
     * @param templateModelId 同族模板模型标识
     * @return 注册后的模型键
     */
    String registerExternalDirectory(String dirPath, String templateModelId);

    /**
     * 触发内置模型的全量发现（幂等）。
     */
    void discoverAll();

    /**
     * 已注册的全部模型标识。
     *
     * @return 模型标识列表
     */
    List<String> modelIds();

    /**
     * 查询模型注册信息中的硬件建议。
     *
     * @param modelId 模型标识
     * @return 硬件配置；模型未注册返回 {@code null}
     */
    ModelHardware hardwareOf(String modelId);

    /**
     * 模型硬件建议（与推理引擎 HardwareConfig 同字段，能力侧自有类型）。
     *
     * @param device      设备：cpu / gpu / auto
     * @param minVramMb   GPU 运行所需最低显存（MB）
     * @param recommended 是否为推荐模型
     * @param description 描述信息，可为空
     */
    record ModelHardware(String device, long minVramMb, boolean recommended, String description) {
    }
}
