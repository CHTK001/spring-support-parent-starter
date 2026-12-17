package com.chua.starter.lowcode.entity;

/**
 * 页面发布历史快照。
 *
 * <p>每次发布写入一条：版本号取自发布时的草稿修订号，内容为该时刻冻结的 schema。
 * 回滚只是把快照内容写回草稿，不改变线上已发布内容，必须再发布才生效。</p>
 *
 * @param id        快照主键
 * @param pageId    所属页面
 * @param versionNo 发布版本号
 * @param name      发布时的页面名称
 * @param type      发布时的页面类型
 * @param schema    发布时的 schema（JSON 文本）
 * @param gmtCreate 发布时间（epoch 毫秒）
 * @author CH
 * @since 4.0.0.51
 */
public record LowcodePageVersion(
        String id,
        String pageId,
        int versionNo,
        String name,
        String type,
        String schema,
        long gmtCreate) {
}
