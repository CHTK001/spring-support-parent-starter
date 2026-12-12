package com.chua.starter.datapool.support.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据库备份任务表级进度实体
 *
 * <p>对应表 {@code ms_backup_task_item}：一个备份任务下每张表一条进度记录，
 * 用于「按表续跑」判断哪些表已完成，以及记录每张表的产物目录与行数。</p>
 *
 * @author CH
 * @since 2026/11/24
 */
@Data
@Schema(description = "数据库备份任务表级进度")
@TableName("ms_backup_task_item")
public class MsBackupTaskItem implements Serializable {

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
     * 任务 ID
     */
    @Schema(description = "任务 ID")
    private Long taskId;

    /**
     * 表名
     */
    @Schema(description = "表名")
    private String tableName;

    /**
     * 表状态
     */
    @Schema(description = "表状态")
    private String itemStatus;

    /**
     * 导出/预估行数
     */
    @Schema(description = "导出/预估行数")
    private Long itemRows;

    /**
     * 该表产物目录
     */
    @Schema(description = "该表产物目录")
    private String backupPath;

    /**
     * 失败原因
     */
    @Schema(description = "失败原因")
    private String itemError;

    /**
     * 开始时间
     */
    @Schema(description = "开始时间")
    private LocalDateTime startedAt;

    /**
     * 结束时间
     */
    @Schema(description = "结束时间")
    private LocalDateTime finishedAt;

    /**
     * 创建时间
     */
    @Schema(description = "创建时间")
    private LocalDateTime createTime;
}