package com.chua.starter.datapool.support.model;

/**
 * 同步执行日志分页查询条件。
 *
 * <p>「同步日志」页的列表筛选全部收在一个查询对象里：任务、状态、触发方式、
 * 日志正文关键词，以及按失败归类筛选。{@code failureGroup} 传的是
 * {@code classifyFailure} 产出的标签（如「字段/列问题」），由服务端按同一套
 * 归类规则过滤，前端不得把标签当正文关键词使用。</p>
 *
 * @param page         页码（从 1 开始，缺省 1）
 * @param size         每页条数（1~500，缺省 12）
 * @param taskId       任务 ID（可选）
 * @param status       执行状态（SUCCESS / FAILED，可选）
 * @param trigger      触发方式（MANUAL / SCHEDULE 等，可选）
 * @param keyword      过程日志正文关键词（可选，LIKE 匹配）
 * @param failureGroup 失败归类标签（可选，按归类规则精确匹配）
 * @author CH
 * @since 4.0.0.51
 */
public record SyncRunLogQueryRequest(
        long page,
        long size,
        Long taskId,
        String status,
        String trigger,
        String keyword,
        String failureGroup) {

    /** 缺省分页值：第 1 页、每页 12 条（与前端表格默认一致） */
    public SyncRunLogQueryRequest {
        page = page <= 0 ? 1 : page;
        size = size <= 0 ? 12 : size;
    }
}
