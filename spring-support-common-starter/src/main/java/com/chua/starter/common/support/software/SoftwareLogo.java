package com.chua.starter.common.support.software;

/**
 * 软件图标信息。
 *
 * @param url      图标地址
 * @param mimeType 内容类型，未知为 {@code null}
 * @author 黄月英
 */
public record SoftwareLogo(String url, String mimeType) {

    /**
     * 仅知道地址时的快捷构造。
     *
     * @param url 图标地址
     * @return 图标信息
     */
    public static SoftwareLogo of(String url) {
        return new SoftwareLogo(url, null);
    }
}
