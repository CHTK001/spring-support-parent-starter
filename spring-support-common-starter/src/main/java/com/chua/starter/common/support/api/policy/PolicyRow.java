package com.chua.starter.common.support.api.policy;

/**
 * 策略存储行（实体）。
 *
 * <p>一行即一个「模块 + 配置键」：{@code module} 为策略模块键，{@code configKey} 为键名，
 * {@code configValue} 为值文本（布尔写 {@code true/false}、数字写十进制、列表写逗号分隔）。
 * 列名与 FileEngine 的 CSV 表头一一对应（字段名即列名）。</p>
 *
 * @author CH
 * @since 4.0.0.52
 */
public class PolicyRow {

    /**
     * 策略模块键（cors / codec / nonce / path / oauth / ai-moderation…）。
     */
    private String module;

    /**
     * 配置键名。
     */
    private String configKey;

    /**
     * 配置值文本。
     */
    private String configValue;

    /**
     * 值类型提示（string / boolean / number / list），仅供前端渲染表单。
     */
    private String valueType;

    /**
     * 配置说明（前端表单 suffix 提示来源）。
     */
    private String description;

    /**
     * 是否启用（空 = 启用；不同引擎回读形态不一，故以字符串承载）。
     */
    private String enabled;

    /**
     * 更新时间（ISO 文本，仅供台账展示）。
     */
    private String updatedAt;

    /**
     * 无参构造（FileEngine 反射实例化需要）。
     */
    public PolicyRow() {
    }

    /**
     * 全参构造。
     *
     * @param module      模块键
     * @param configKey   配置键名
     * @param configValue 配置值文本
     * @param valueType   值类型
     * @param description 说明
     * @param enabled     是否启用
     * @param updatedAt   更新时间
     */
    public PolicyRow(String module, String configKey, String configValue, String valueType,
                     String description, String enabled, String updatedAt) {
        this.module = module;
        this.configKey = configKey;
        this.configValue = configValue;
        this.valueType = valueType;
        this.description = description;
        this.enabled = enabled;
        this.updatedAt = updatedAt;
    }

    /**
     * 获取模块键。
     *
     * @return 模块键
     */
    public String getModule() {
        return module;
    }

    /**
     * 设置模块键。
     *
     * @param module 模块键
     */
    public void setModule(String module) {
        this.module = module;
    }

    /**
     * 获取配置键名。
     *
     * @return 配置键名
     */
    public String getConfigKey() {
        return configKey;
    }

    /**
     * 设置配置键名。
     *
     * @param configKey 配置键名
     */
    public void setConfigKey(String configKey) {
        this.configKey = configKey;
    }

    /**
     * 获取配置值文本。
     *
     * @return 配置值
     */
    public String getConfigValue() {
        return configValue;
    }

    /**
     * 设置配置值文本。
     *
     * @param configValue 配置值
     */
    public void setConfigValue(String configValue) {
        this.configValue = configValue;
    }

    /**
     * 获取值类型。
     *
     * @return 值类型
     */
    public String getValueType() {
        return valueType;
    }

    /**
     * 设置值类型。
     *
     * @param valueType 值类型
     */
    public void setValueType(String valueType) {
        this.valueType = valueType;
    }

    /**
     * 获取说明。
     *
     * @return 说明
     */
    public String getDescription() {
        return description;
    }

    /**
     * 设置说明。
     *
     * @param description 说明
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * 获取是否启用。
     *
     * @return 是否启用（true/false 文本）
     */
    public String getEnabled() {
        return enabled;
    }

    /**
     * 设置是否启用。
     *
     * @param enabled 是否启用
     */
    public void setEnabled(String enabled) {
        this.enabled = enabled;
    }

    /**
     * 获取更新时间。
     *
     * @return 更新时间
     */
    public String getUpdatedAt() {
        return updatedAt;
    }

    /**
     * 设置更新时间。
     *
     * @param updatedAt 更新时间
     */
    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }
}
