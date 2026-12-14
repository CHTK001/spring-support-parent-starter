package com.chua.starter.common.support.api.policy;

import java.util.List;
import java.util.Map;

/**
 * 策略存储契约。
 *
 * <p>一行一个「模块 + 键」。默认实现为 FileEngine 文件模式（见 {@link FilePolicyStore}）：
 * 策略量小、单写者、重启即读回，文件足够且零数据库依赖。需要多实例共享时
 * 换实现即可，策略中心不依赖具体存储。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public interface PolicyStore {

    /**
     * 读取指定模块的全部配置（键 → 值文本）。
     *
     * @param module 模块键
     * @return 配置映射，无数据时空映射
     */
    Map<String, String> getModuleConfig(String module);

    /**
     * 读取全部策略行（台账展示用）。
     *
     * @return 全部行
     */
    List<PolicyRow> listAll();

    /**
     * 读取单个键的值。
     *
     * @param module    模块键
     * @param configKey 键名
     * @return 值文本，不存在返回 null
     */
    String get(String module, String configKey);

    /**
     * 写入/更新单个键（不存在则新增）。
     *
     * @param module      模块键
     * @param configKey   键名
     * @param configValue 值文本
     * @param valueType   值类型提示
     * @param description 说明
     * @return 影响行数
     */
    int put(String module, String configKey, String configValue, String valueType, String description);

    /**
     * 删除单个键。
     *
     * @param module    模块键
     * @param configKey 键名
     * @return 影响行数
     */
    int delete(String module, String configKey);

    /**
     * 整模块替换（先删后写，保证旧键不残留）。
     *
     * @param module 模块键
     * @param config 键 → 值文本
     * @return 写入行数
     */
    int replaceModule(String module, Map<String, String> config);
}
