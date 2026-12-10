package com.chua.starter.common.support.software;

import java.util.ArrayList;
import java.util.List;

/**
 * 提供给提供商实现的配置快照。
 *
 * @param name         软件名（匹配键）
 * @param aliases      别名
 * @param namePatterns 名称匹配模式
 * @param filePatterns 文件匹配模式
 * @param officialSite 官网
 * @param releasePage  发布页
 * @param githubRepo   GitHub 仓库（{@code owner/repo}）
 * @param downloadUrl  下载地址模板（支持 {version}）
 * @param versionIndex 版本索引（JSON 或页面地址）
 * @param format       安装包格式
 * @param platform     平台
 * @param architecture 架构
 * @param vendor       来源
 * @param region       地区
 * @param category     分类
 * @param logoUrl      图标地址
 * @param note         备注
 * @author 黄月英
 */
public record SoftwareProviderConfig(String name, List<String> aliases, List<String> namePatterns,
                                     List<String> filePatterns, String officialSite, String releasePage,
                                     String githubRepo, String downloadUrl, String versionIndex, String format,
                                     String platform, String architecture, String vendor, String region,
                                     String category, String logoUrl, String note) {

    public SoftwareProviderConfig {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        namePatterns = namePatterns == null ? List.of() : List.copyOf(namePatterns);
        filePatterns = filePatterns == null ? List.of() : List.copyOf(filePatterns);
    }

    /**
     * 平台，缺省 {@code windows}。
     *
     * @return 平台
     */
    public String platformOrDefault() {
        return blank(this.platform) ? "windows" : this.platform.trim().toLowerCase();
    }

    /**
     * 架构，缺省 {@code any}。
     *
     * @return 架构
     */
    public String architectureOrDefault() {
        return blank(this.architecture) ? "any" : this.architecture.trim().toLowerCase();
    }

    /**
     * 分类，缺省 {@code software}。
     *
     * @return 分类
     */
    public String categoryOrDefault() {
        return blank(this.category) ? "software" : this.category.trim().toLowerCase();
    }

    /**
     * 声明支持的安装包格式。
     *
     * @return 格式列表
     */
    public List<String> formats() {
        List<String> out = new ArrayList<>();
        if (blank(this.format)) {
            return out;
        }
        for (String item : this.format.split("[,;\\s]+")) {
            if (!item.isBlank()) {
                out.add(item.trim().toLowerCase());
            }
        }
        return out;
    }

    /**
     * 是否存在可用于枚举版本的来源。
     *
     * @return 是否可枚举
     */
    public boolean hasVersionSource() {
        return !blank(this.githubRepo) || !blank(this.versionIndex) || !blank(this.downloadUrl)
                || !blank(this.releasePage) || !blank(this.officialSite);
    }

    /**
     * 可用于文件/页面匹配的产品名（名称 + 别名）。
     *
     * @return 产品名数组
     */
    public String[] productNames() {
        List<String> names = new ArrayList<>();
        if (!blank(this.name)) {
            names.add(this.name.trim());
        }
        names.addAll(this.aliases);
        return names.toArray(String[]::new);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
