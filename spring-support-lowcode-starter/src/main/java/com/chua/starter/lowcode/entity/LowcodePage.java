package com.chua.starter.lowcode.entity;

import java.util.Objects;

/**
 * 低代码页面（搭建产物）。
 *
 * <p>一条记录同时保存「草稿」与「已发布快照」：{@code schema} 是当前编辑内容，
 * {@code publishedSchema} 是最近一次发布时的内容，渲染端只读取已发布快照，
 * 编辑中的改动不会影响线上页面。</p>
 *
 * @param id               主键
 * @param code             页面编码，创建后不可修改，全局唯一
 * @param name             页面名称
 * @param type             页面类型：PAGE 页面 / FORM 表单
 * @param schema           草稿 schema（JSON 文本）
 * @param status           状态：DRAFT 草稿 / PUBLISHED 已发布
 * @param version          当前草稿修订号，每次保存自增
 * @param publishedVersion 最近一次发布的修订号，0 表示从未发布
 * @param publishedSchema  已发布 schema（JSON 文本），未发布为 null
 * @param gmtCreate        创建时间（epoch 毫秒）
 * @param gmtModified      最后修改时间（epoch 毫秒）
 * @author CH
 * @since 4.0.0.51
 */
public record LowcodePage(
        String id,
        String code,
        String name,
        String type,
        String schema,
        String status,
        int version,
        int publishedVersion,
        String publishedSchema,
        long gmtCreate,
        long gmtModified) {

    /**
     * 紧凑构造器：规整可空字段，避免下游到处判空。
     */
    public LowcodePage {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(code, "code");
        name = name == null ? "" : name;
        type = type == null || type.isBlank() ? LowcodePageType.PAGE.name() : type;
        schema = schema == null ? "{\"type\":\"page\",\"items\":[]}" : schema;
        status = status == null || status.isBlank() ? LowcodePageStatus.DRAFT.name() : status;
        publishedVersion = Math.max(publishedVersion, 0);
    }
}
