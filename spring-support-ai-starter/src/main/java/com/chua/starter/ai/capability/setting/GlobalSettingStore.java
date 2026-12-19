package com.chua.starter.ai.capability.setting;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 全局设置持久层端口（{@code sys_ai_global_setting}）。
 *
 * <p>能力模块的默认实现（{@code DefaultGlobalSettingReader}、{@code GlobalSettingInitializer}、
 * {@code OnnxModelParamService}）只依赖本契约；真正的 MyBatis 持久化与缓存由 api 业务侧适配器提供。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public interface GlobalSettingStore {

    /**
     * 读取全局设置值（走实现方缓存，缓存异常由实现方处理或抛出）。
     *
     * @param group 分组
     * @param field 字段名
     * @return 值，未配置时为空
     */
    Optional<String> getValue(String group, String field);

    /**
     * 直读全局设置值（不经缓存）。
     *
     * @param group 分组
     * @param field 字段名
     * @return 值，未配置时为空
     */
    Optional<String> getValueDirect(String group, String field);

    /**
     * 写入或更新一个全局设置项（落库并刷新缓存）。
     *
     * @param group       分组
     * @param field       字段名
     * @param value       值
     * @param description 说明
     */
    void upsertValue(String group, String field, String value, String description);

    /**
     * 列出指定分组的全部设置项。
     *
     * @param group 分组
     * @return 字段行列表（field/value/valueType/description/sort 等）
     */
    List<Map<String, Object>> list(String group);

    /**
     * 整体替换一个分组的配置。
     *
     * @param request 请求体（group / fields）
     */
    void replace(Object request);

    /**
     * 增量写入单个配置项。
     *
     * @param group       分组
     * @param field       字段名
     * @param value       默认值
     * @param valueType   值类型
     * @param description 说明
     * @param sort        排序
     */
    void upsertField(String group, String field, String value, String valueType, String description, int sort);

    /**
     * 同步分组内各字段的描述文案（不覆盖已保存的值）。
     *
     * @param group               分组
     * @param fieldToDescription  字段名 → 描述
     * @return 实际更新的字段数
     */
    int syncDescriptions(String group, Map<String, String> fieldToDescription);
}
