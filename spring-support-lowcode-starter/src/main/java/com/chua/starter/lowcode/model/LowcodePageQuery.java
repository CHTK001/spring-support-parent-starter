package com.chua.starter.lowcode.model;

/**
 * 页面列表查询条件。
 *
 * <p>用 record 承载 4 个位置参数，配合 {@code @ModelAttribute} 绑定 GET 查询串；
 * 分页默认值写进紧凑构造器，不依赖 {@code @RequestParam(defaultValue = ...)}。</p>
 *
 * @param keyword  名称/编码关键字，空串表示不过滤
 * @param type     页面类型，空串表示全部
 * @param status   状态，空串表示全部
 * @param page     页码，从 1 开始
 * @param pageSize 每页条数
 * @author CH
 * @since 4.0.0.51
 */
public record LowcodePageQuery(
        String keyword,
        String type,
        String status,
        Integer page,
        Integer pageSize) {

    /**
     * 紧凑构造器：规整关键字与分页边界。
     */
    public LowcodePageQuery {
        keyword = keyword == null ? "" : keyword.trim();
        type = type == null ? "" : type.trim();
        status = status == null ? "" : status.trim();
        page = page == null || page < 1 ? 1 : page;
        pageSize = pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, 200);
    }

    /**
     * 分页偏移量。
     *
     * @return SQL 偏移
     */
    public int offset() {
        return (page - 1) * pageSize;
    }
}
