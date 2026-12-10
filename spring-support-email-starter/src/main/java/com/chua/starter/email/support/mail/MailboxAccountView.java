package com.chua.starter.email.support.mail;

import java.io.Serializable;
import java.util.Collections;
import java.util.Map;

/**
 * 邮件域看到的账号视图。
 *
 * <p><b>为什么不是 {@code SysAccount}</b>：本模块属于底层能力层，不能依赖 API 层的账号实体，
 * 否则形成 {@code parent → api} 的反向依赖（{@code 规则.md} R4）。上层（account）把自己的
 * 账号映射成本视图交给本模块，本模块只读这里暴露的字段。</p>
 *
 * <p>凭据不在这里：明文口令由 {@link MailboxCredentialResolver#secret(String)} 单独提供，
 * 视图本身不允许携带任何密文或明文口令，避免被日志、缓存、序列化带出。</p>
 *
 * @param accountId      账号标识（上层主键）
 * @param kind           账号种类，如 {@code EMAIL} / {@code SMS} / {@code PHONE}
 * @param name           展示名
 * @param username       邮箱地址 / 手机号 / 登录名
 * @param vendor         服务商标识（短信、临时邮箱等按厂商选实现）
 * @param endpoint       服务地址（SMTP 主机等；可空）
 * @param status         状态，{@code 1} 启用、{@code 0} 停用
 * @param defaultAccount 是否该种类的默认账号
 * @param owner          归属人；为空表示部署级共享
 * @param config         扩展配置（IMAP 主机、收信模式、临时邮箱标记等），不可变
 * @author CH
 * @since 4.0.0.51
 */
public record MailboxAccountView(
        String accountId,
        String kind,
        String name,
        String username,
        String vendor,
        String endpoint,
        Integer status,
        Boolean defaultAccount,
        String owner,
        Map<String, Object> config) implements Serializable {

    /**
     * 规范化：配置为空时给空 Map，避免调用方到处判空。
     */
    public MailboxAccountView {
        config = config == null ? Collections.emptyMap() : Collections.unmodifiableMap(config);
    }

    /**
     * 账号是否启用。
     *
     * @return 启用返回 {@code true}
     */
    public boolean enabled() {
        return status != null && status == 1;
    }

    /**
     * 读取配置项（{@code config} 里的原始值）。
     *
     * @param key 配置键
     * @return 配置值；不存在返回 {@code null}
     */
    public Object config(String key) {
        return config.get(key);
    }

    /**
     * 读取配置项的字符串形式（去空白）。
     *
     * @param key 配置键
     * @return 非空字符串；不存在或空白返回 {@code null}
     */
    public String configText(String key) {
        Object value = config.get(key);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    /**
     * 账号标识（JavaBean 访问器，供既有调用点与序列化框架使用）。
     *
     * @return 账号标识
     */
    public String getAccountId() {
        return accountId;
    }

    /**
     * 账号种类。
     *
     * @return 种类
     */
    public String getKind() {
        return kind;
    }

    /**
     * 展示名。
     *
     * @return 展示名
     */
    public String getName() {
        return name;
    }

    /**
     * 登录名 / 邮箱地址。
     *
     * @return 登录名
     */
    public String getUsername() {
        return username;
    }

    /**
     * 服务商标识。
     *
     * @return 厂商
     */
    public String getVendor() {
        return vendor;
    }

    /**
     * 服务地址。
     *
     * @return 地址
     */
    public String getEndpoint() {
        return endpoint;
    }

    /**
     * 状态。
     *
     * @return 状态
     */
    public Integer getStatus() {
        return status;
    }

    /**
     * 是否默认账号。
     *
     * @return 默认账号
     */
    public Boolean getDefaultAccount() {
        return defaultAccount;
    }

    /**
     * 归属人。
     *
     * @return 归属人
     */
    public String getOwner() {
        return owner;
    }

    /**
     * 扩展配置。
     *
     * @return 配置
     */
    public Map<String, Object> getConfig() {
        return config;
    }
}
