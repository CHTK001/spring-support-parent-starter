package com.chua.starter.datapool.support.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据库备份任务队列实体
 *
 * <p>对应表 {@code ms_backup_task}：一条记录是一次待执行/已执行的整库或选表备份，
 * 由 {@code BackupQueueService} 领取并推进状态（PENDING/RUNNING/SUCCESS/FAILED/INTERRUPTED/CANCELLED）。</p>
 *
 * @author CH
 * @since 2026/11/24
 */
@Data
@Schema(description = "数据库备份任务队列")
@TableName("ms_backup_task")
public class MsBackupTask implements Serializable {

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
     * 目标数据源 ID，空=宿主默认库
     */
    @Schema(description = "目标数据源 ID，空=宿主默认库")
    private Long taskDatasourceId;

    /**
     * 选表 JSON 数组，空=全部
     */
    @Schema(description = "选表 JSON 数组，空=全部")
    private String taskTables;

    /**
     * 是否导出数据：1 是 / 0 仅表结构
     */
    @Schema(description = "是否导出数据：1 是 / 0 仅表结构")
    private Integer taskIncludeData;

    /**
     * 中断恢复：RESUME 按表续跑 / RESTART 整任务重跑
     */
    @Schema(description = "中断恢复：RESUME 按表续跑 / RESTART 整任务重跑")
    private String taskResumeMode;

    /**
     * 任务状态
     */
    @Schema(description = "任务状态")
    private String taskStatus;

    /**
     * 已尝试次数
     */
    @Schema(description = "已尝试次数")
    private Integer taskAttempt;

    /**
     * 下次可执行时间
     */
    @Schema(description = "下次可执行时间")
    private LocalDateTime taskNextRunAt;

    /**
     * 开始时间
     */
    @Schema(description = "开始时间")
    private LocalDateTime taskStartedAt;

    /**
     * 结束时间
     */
    @Schema(description = "结束时间")
    private LocalDateTime taskFinishedAt;

    /**
     * 最近一次产物目录
     */
    @Schema(description = "最近一次产物目录")
    private String taskBackupPath;

    /**
     * 失败原因
     */
    @Schema(description = "失败原因")
    private String taskError;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;
}