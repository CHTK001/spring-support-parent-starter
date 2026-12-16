package com.chua.starter.lowcode.model;

/**
 * 页面创建/更新请求。
 *
 * @param code   页面编码；更新时忽略（编码不可改）
 * @param name   页面名称
 * @param type   页面类型：PAGE / FORM
 * @param schema 页面 schema（JSON 文本）
 * @author CH
 * @since 4.0.0.51
 */
public record LowcodePageRequest(
        String code,
        String name,
        String type,
        String schema) {
}
