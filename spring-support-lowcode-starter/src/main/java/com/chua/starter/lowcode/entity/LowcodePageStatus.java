package com.chua.starter.lowcode.entity;

/**
 * 页面状态。
 *
 * @author CH
 * @since 4.0.0.51
 */
public enum LowcodePageStatus {

    /**
     * 草稿：有未发布改动（或从未发布）。
     */
    DRAFT,

    /**
     * 已发布：草稿内容与线上快照一致。
     */
    PUBLISHED
}
