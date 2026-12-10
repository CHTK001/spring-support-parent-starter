package com.chua.starter.common.support.software;

import java.io.IOException;

/**
 * 软件提供商使用的 HTTP 读取契约。
 *
 * <p>由宿主（software starter）提供实现，提供商只需按需读取页面或 JSON，
 * 不直接依赖具体 HTTP 客户端。</p>
 *
 * @author 黄月英
 */
public interface SoftwareHttp {

    /**
     * 读取文本内容，超时由实现决定。
     *
     * @param url     目标地址
     * @param maxBytes 最大读取字节数
     * @return 文本内容
     * @throws IOException 读取失败
     */
    String getText(String url, int maxBytes) throws IOException;

    /**
     * 读取文本内容，失败时返回空串而不抛异常。
     *
     * @param url      目标地址
     * @param maxBytes 最大读取字节数
     * @return 文本内容，失败为空串
     */
    String getTextQuiet(String url, int maxBytes);

    /**
     * 读取内容长度（HEAD 或元数据），不可用返回 {@code -1}。
     *
     * @param url 目标地址
     * @return 字节数
     */
    long contentLength(String url);

    /**
     * 单页最大字节数（由宿主配置）。
     *
     * @return 字节数
     */
    int maxPageBytes();
}
