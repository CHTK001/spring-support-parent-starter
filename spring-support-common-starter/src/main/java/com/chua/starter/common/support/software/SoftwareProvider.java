package com.chua.starter.common.support.software;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

/**
 * 软件版本来源提供商 SPI。
 *
 * <p>实现按 {@code META-INF/extensions} 注册；解析器会按优先级依次询问
 * {@link #supports(SoftwareProviderConfig)} 为真的实现，并把结果合并去重。</p>
 *
 * @author 黄月英
 */
public interface SoftwareProvider {

    /**
     * 实现名（用于排序与日志）。
     *
     * @return 名称
     */
    String name();

    /**
     * 是否适用于该配置。
     *
     * @param config 配置
     * @return 是否适用
     */
    default boolean supports(SoftwareProviderConfig config) {
        return config != null;
    }

    /**
     * 枚举可用版本。
     *
     * @param config 配置
     * @param http   HTTP 读取器
     * @return 版本列表
     * @throws IOException 读取失败
     */
    List<SoftwareVersionInfo> listVersions(SoftwareProviderConfig config, SoftwareHttp http) throws IOException;

    /**
     * 解析指定版本的下载直链（模板类提供商才需要）。
     *
     * @param config  配置
     * @param version 版本
     * @param http    HTTP 读取器
     * @return 下载地址
     */
    default Optional<String> resolveDownloadUrl(SoftwareProviderConfig config, String version, SoftwareHttp http) {
        return Optional.empty();
    }

    /**
     * 解析图标：优先显式 logoUrl，其次官网/发布页的常见图标文件。
     *
     * @param config 配置
     * @param http   HTTP 读取器
     * @return 图标信息
     */
    default Optional<SoftwareLogo> resolveLogo(SoftwareProviderConfig config, SoftwareHttp http) {
        if (config == null) {
            return Optional.empty();
        }
        if (config.logoUrl() != null && !config.logoUrl().isBlank()) {
            return Optional.of(SoftwareLogo.of(config.logoUrl().trim()));
        }
        for (String site : new String[]{config.officialSite(), config.releasePage()}) {
            if (site == null || site.isBlank()) {
                continue;
            }
            String base = siteBase(site);
            if (base == null) {
                continue;
            }
            for (String candidate : candidateIcons(base)) {
                if (http.contentLength(candidate) > 0L) {
                    return Optional.of(SoftwareLogo.of(candidate));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * 取站点根（scheme + host + port）。
     *
     * @param url 地址
     * @return 站点根，非法地址返回 {@code null}
     */
    static String siteBase(String url) {
        try {
            URI uri = URI.create(url.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            sb.append(uri.getScheme()).append("://").append(uri.getHost());
            if (uri.getPort() > 0) {
                sb.append(':').append(uri.getPort());
            }
            return sb.toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 常见图标文件候选（按优先级）。
     *
     * @param base 站点根
     * @return 候选地址
     */
    static List<String> candidateIcons(String base) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        out.add(base + "/apple-touch-icon.png");
        out.add(base + "/favicon.png");
        out.add(base + "/favicon.ico");
        return new ArrayList<>(out);
    }
}
