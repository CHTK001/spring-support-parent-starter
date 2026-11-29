package com.chua.starter.account.channel.support;

import com.chua.starter.account.channel.service.AccountChannelPlatformAccess;
import com.chua.starter.account.channel.store.SysAccountChannel;

import java.util.List;
import java.util.Locale;

/**
 * 渠道目录共用的平台分类，避免详情、列表及展示扩展各自判断。
 *
 * @author CH
 */
public final class AccountChannelPlatforms {

    /** 由账号模块物化、承载模型资产的免登录渠道平台前缀。 */
    private static final List<String> KEYLESS_CHANNEL_PREFIXES = List.of("chat-", "image-", "video-", "model3d-");

    private AccountChannelPlatforms() {
    }

    /**
     * 判断固定的本地推理渠道标识。
     * @param providerId 渠道标识
     * @return 是否为本地推理渠道
     */
    public static boolean isOnnxProvider(String providerId) {
        return providerId != null && AccountChannelPlatformAccess.PLATFORM_ONNX.equalsIgnoreCase(providerId.trim());
    }

    /**
     * 判断平台是否包含本地推理能力。
     * @param platform 平台标识
     * @return 是否为本地推理平台
     */
    public static boolean isOnnxPlatform(String platform) {
        return platform != null && platform.toLowerCase(Locale.ROOT).contains("onnx");
    }

    /**
     * 按固定标识或平台识别本地推理渠道。
     * @param provider 渠道行
     * @return 是否为本地推理渠道
     */
    public static boolean isOnnxRow(SysAccountChannel provider) {
        if (provider == null) {
            return false;
        }
        return isOnnxProvider(provider.getProviderId()) || isOnnxPlatform(provider.getPlatform());
    }

    /**
     * 判断固定的浏览器推理渠道标识。
     * @param providerId 渠道标识
     * @return 是否为浏览器推理渠道
     */
    public static boolean isWebProvider(String providerId) {
        return providerId != null && AccountChannelPlatformAccess.PLATFORM_WEB.equalsIgnoreCase(providerId.trim());
    }

    /**
     * 判断浏览器推理平台。
     * @param platform 平台标识
     * @return 是否为浏览器推理平台
     */
    public static boolean isWebPlatform(String platform) {
        return platform != null && AccountChannelPlatformAccess.PLATFORM_WEB.equalsIgnoreCase(platform.trim());
    }

    /**
     * 按固定标识或平台识别浏览器推理渠道。
     * @param provider 渠道行
     * @return 是否为浏览器推理渠道
     */
    public static boolean isWebRow(SysAccountChannel provider) {
        if (provider == null) {
            return false;
        }
        return isWebProvider(provider.getProviderId()) || isWebPlatform(provider.getPlatform());
    }

    /**
     * 判断渠道目录物化的 OAuth 行。
     * @param provider 渠道行
     * @return 是否使用 OAuth 认证方案
     */
    public static boolean isOAuthChannelRow(SysAccountChannel provider) {
        return provider != null && "oauth".equalsIgnoreCase(provider.getAuthScheme());
    }

    /**
     * 判断承载模型、须保留在目录中的免费或免登录渠道行。
     * @param provider 渠道行
     * @return 是否为免费或免登录渠道
     */
    public static boolean isFreeChannelRow(SysAccountChannel provider) {
        if (provider == null) {
            return false;
        }
        if (ProviderRouteTargets.isFreeChannel(provider.getPlatform())) {
            return true;
        }
        return isKeylessChannelPlatform(provider.getPlatform());
    }

    /**
     * 判断对话、图像、视频或三维免登录渠道的平台前缀。
     * @param platform 平台标识
     * @return 是否为免登录内置渠道平台
     */
    public static boolean isKeylessChannelPlatform(String platform) {
        if (platform == null) {
            return false;
        }
        String value = platform.trim().toLowerCase(Locale.ROOT);
        for (String prefix : KEYLESS_CHANNEL_PREFIXES) {
            if (value.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
