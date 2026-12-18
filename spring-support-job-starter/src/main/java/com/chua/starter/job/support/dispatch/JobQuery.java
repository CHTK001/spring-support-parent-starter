package com.chua.starter.job.support.dispatch;

import lombok.Data;

/**
 * 任务分页查询条件。
 *
 * @since 4.0.0.42
 * @author CH
 */
@Data
public class JobQuery {

    /**
     * 页码, 从 1 开始
     */
    private Integer pageNum = 1;

    /**
     * 每页条数
     */
    private Integer pageSize = 10;

    /**
     * 分组精确匹配, 可空
     */
    private String group;

    /**
     * 任务键/名称/描述模糊匹配, 可空
     */
    private String keyword;

    /**
     * 调度状态: 0-停止 1-运行, 可空
     */
    private Integer status;

    /**
     * 分发模式精确匹配 (LOCAL/REMOTE), 可空
     */
    private String dispatchMode;

    /**
     * 任务类型: SCHEDULED-按 cron/固定频率自动调度; DISPATCH-只登记待手动派发(NONE 且停用), 可空
     *
     * <p>口径与 {@code JobRuntimeVO#taskTypeOf} 完全一致：{@code scheduleType=NONE} 且未启用才算派发任务，
     * 其余（含启用的 NONE 行）都算调度任务。过滤必须下推到 SQL/内存两侧，不能只在前端裁剪，
     * 否则分页总数与当前页内容会与筛选条件不一致。</p>
     */
    private String taskType;
}
