package com.chua.starter.ai.capability.model;

import java.util.Map;
import java.util.Set;

/**
 * 模型级运行参数存储端口（对应推理引擎进程内的 {@code ModelParams}）。
 *
 * <p>能力模块（{@code ModelParamBridge}、{@code OnnxModelParamService}）只依赖本契约读写模型级参数
 * （device / threshold 等）；底层静态存储由 api 业务侧适配器桥接，避免能力模块编译依赖推理引擎。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface ModelParamStore {

    /**
     * 读取某模型的全部参数（只读视图）。
     *
     * @param modelId 模型标识
     * @return 参数表，无参数时返回空映射
     */
    Map<String, Object> get(String modelId);

    /**
     * 覆盖写入某模型的全部参数。
     *
     * @param modelId 模型标识
     * @param params  参数表
     */
    void put(String modelId, Map<String, Object> params);

    /**
     * 合并写入某模型的参数（同名键覆盖）。
     *
     * @param modelId 模型标识
     * @param params  待合并参数
     */
    void putAll(String modelId, Map<String, Object> params);

    /**
     * 移除某模型的全部参数。
     *
     * @param modelId 模型标识
     */
    void remove(String modelId);

    /**
     * 列出当前已保存参数的全部模型标识。
     *
     * @return 模型标识集合
     */
    Set<String> getAllKeys();

    /**
     * 解析某模型当前生效的推理设备（含 provider 级覆盖，缺省回落模型级 device 参数）。
     *
     * @param modelId 模型标识
     * @param options 调用方显式覆盖参数，可为空
     * @return 设备名（cpu / gpu / auto）；无法确定时返回 {@code null}
     */
    String resolveDevice(String modelId, Map<String, Object> options);
}
