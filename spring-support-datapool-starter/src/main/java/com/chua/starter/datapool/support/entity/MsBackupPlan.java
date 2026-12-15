package com.chua.starter.datapool.support.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据库备份计划实体
 *
 * <p>对应表 {@code ms_backup_plan}：一条计划到点只往现有备份队列入队一个任务，
 * 执行仍走 {@code BackupQueueService} 的单任务锁与进度台账，不另起执行引擎。</p>
 *
 * @author CH
 * @since 2026/12/15
 */
@Data
@Schema(description = "数据库备份计划")
@TableName("ms_backup_plan")
public class MsBackupPlan implements Serializable {

    /**
     * 串行版本UID
     */
    private static final long serialVersionUID = 1L;

    /**
     * 主键
     */
    @TableId(value = "id", type = IdType.AUTO)
    @Schema(description = "主键")
    private Long id;

    /**
     * 计划名称
     */
    @Schema(description = "计划名称")
    private String planName;

    /**
     * 目标数据源 ID，空=宿主默认库
     */
    @Schema(description = "目标数据源 ID，空=宿主默认库")
    private Long planDatasourceId;

    /**
     * 选表 JSON 数组，空=全部
     */
    @Schema(description = "选表 JSON 数组，空=全部")
    private String planTables;

    /**
     * 是否导出数据：1 是 / 0 仅表结构
     */
    @Schema(description = "是否导出数据：1 是 / 0 仅表结构")
    private Integer planIncludeData;

    /**
     * 中断恢复：RESUME 按表续跑 / RESTART 整任务重跑
     */
    @Schema(description = "中断恢复：RESUME 按表续跑 / RESTART 整任务重跑")
    private String planResumeMode;

    /**
     * 定时表达式（Spring 6 段 cron），空表示仅手动触发
     */
    @Schema(description = "定时表达式（Spring 6 段 cron），空表示仅手动触发")
    private String planCron;

    /**
     * 是否启用：1 启用 0 停用
     */
    @Schema(description = "是否启用：1 启用 0 停用")
    private Integer planEnabled;

    /**
     * 下次计划执行时间（调度回写）
     */
    @Schema(description = "下次计划执行时间")
    private LocalDateTime planNextRunAt;

    /**
     * 最近一次入队生成的队列任务 ID
     */
    @Schema(description = "最近一次入队生成的队列任务 ID")
    private Long planLastTaskId;

    /**
     * 最近一次触发时间
     */
    @Schema(description = "最近一次触发时间")
    private LocalDateTime planLastRunAt;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;
}
