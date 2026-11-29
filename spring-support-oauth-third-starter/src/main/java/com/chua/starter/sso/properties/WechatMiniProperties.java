package com.chua.starter.sso.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 小程序登录自身的配置；沿用既有配置前缀，不依赖部署壳。 */
@ConfigurationProperties(prefix = "plugin.oauth.third-party.login.wechat-mini")
public record WechatMiniProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("") String clientId,
        @DefaultValue("") String clientSecret,
        @DefaultValue("") String page,
        @DefaultValue("release") String envVersion,
        @DefaultValue("280") int qrCodeWidth) {
    public WechatMiniProperties {
        page = page == null ? "" : page.trim();
        if (!java.util.Set.of("release", "trial", "develop").contains(envVersion)) {
            throw new IllegalArgumentException("小程序版本配置不正确");
        }
        if (qrCodeWidth < 280 || qrCodeWidth > 1280) {
            throw new IllegalArgumentException("小程序码宽度必须在 280 到 1280 之间");
        }
    }

    @Override
    public String toString() {
        return "WechatMiniProperties[redacted]";
    }
}
