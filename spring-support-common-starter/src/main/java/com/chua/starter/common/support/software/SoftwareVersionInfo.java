package com.chua.starter.common.support.software;

/**
 * 一条可下载的软件版本。
 *
 * @param version     版本号（已归一化，不带 v 前缀）
 * @param tag         原始版本标记
 * @param publishedAt 发布时间，未知为 {@code null}
 * @param downloadUrl 下载直链
 * @param prerelease  是否预发布
 * @param fileName    文件名，未知为 {@code null}
 * @param sizeBytes   字节数，未知为 {@code -1}
 * @param sha256      校验值，未知为 {@code null}
 * @param source      来源标识（如 {@code github:owner/repo}）
 * @author 黄月英
 */
public record SoftwareVersionInfo(String version, String tag, String publishedAt, String downloadUrl,
                                  boolean prerelease, String fileName, long sizeBytes, String sha256,
                                  String source) {

    /**
     * 只关心版本与下载地址时的快捷构造。
     *
     * @param version     版本号
     * @param downloadUrl 下载直链
     * @param source      来源标识
     * @return 版本信息
     */
    public static SoftwareVersionInfo of(String version, String downloadUrl, String source) {
        return new SoftwareVersionInfo(version, null, null, downloadUrl, false, null, -1L, null, source);
    }
}
