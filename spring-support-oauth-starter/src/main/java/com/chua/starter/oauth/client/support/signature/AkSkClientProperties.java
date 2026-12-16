package com.chua.starter.oauth.client.support.signature;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * AK/SK 客户端签名配置。
 *
 * <p>装配条件：{@code plugin.oauth.ak-sk.enabled=true}（缺省开启）；签名动作还要求
 * {@code enabled && ak/sk 非空}（{@link #available()}）——缺省未配 AK/SK 时拦截器透传不签名，
 * 配齐凭据即生效，无需再改开关。显式 {@code enabled=false} 才整体不装配。</p>
 * {@link AkSkRequestInterceptor} 才会对 RestTemplate 请求签名。</p>
 *
 * @author CH
 * @since 4.0.0.60
 */
@ConfigurationProperties(prefix = "plugin.oauth.ak-sk")
public class AkSkClientProperties {

    /**
     * 是否启用。
     */
    private boolean enabled = true;

    /**
     * AccessKeyId。
     */
    private String ak;

    /**
     * SecretAccessKey（只用于本地签名，不发送）。
     */
    private String sk;

    /**
     * 是否可用。
     *
     * @return true 表示配置齐全
     */
    public boolean available() {
        return enabled && ak != null && !ak.isBlank() && sk != null && !sk.isBlank();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getAk() {
        return ak;
    }

    public void setAk(String ak) {
        this.ak = ak;
    }

    public String getSk() {
        return sk;
    }

    public void setSk(String sk) {
        this.sk = sk;
    }
}
