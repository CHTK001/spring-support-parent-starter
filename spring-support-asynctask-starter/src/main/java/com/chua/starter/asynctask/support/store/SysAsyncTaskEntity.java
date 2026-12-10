package com.chua.starter.asynctask.support.store;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 异步任务台账实体（{@code sys_async_task}）。
 *
 * <p>只存查询与恢复需要的字段；进度帧与日志不落库。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@Data
@TableName("sys_async_task")
public class SysAsyncTaskEntity {

    /**
     * 主键
     */
    @TableId(type = IdType.INPUT)
    private String taskId;

    /**
     * 链路标识
     */
    private String taskTraceId;

    /**
     * 父任务标识
     */
    private String parentTaskId;

    /**
     * 处理器名
     */
    private String handler;

    /**
     * 业务参数
     */
    private String param;

    /**
     * 状态
     */
    private String state;

    /**
     * 已完成轮次
     */
    private Integer attempt;

    /**
     * 计划轮次
     */
    private Integer replay;

    /**
     * 链深
     */
    private Integer depth;

    /**
     * 计划执行时刻（毫秒）
     */
    private Long planAt;

    /**
     * 受理时间（毫秒）
     */
    private Long createdAt;

    /**
     * 开始时间（毫秒）
     */
    private Long startAt;

    /**
     * 结束时间（毫秒）
     */
    private Long finishAt;

    /**
     * 耗时（毫秒）
     */
    private Long costMs;

    /**
     * 失败原因
     */
    private String error;

    /**
     * 结果文本
     */
    private String result;

    /**
     * 执行节点
     */
    private String nodeId;

    /**
     * 提交人
     */
    private Long ownerUserId;

    /**
     * 标签（逗号分隔）
     */
    private String tags;
}
