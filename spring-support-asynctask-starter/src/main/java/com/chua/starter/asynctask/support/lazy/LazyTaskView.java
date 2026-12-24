package com.chua.starter.asynctask.support.lazy;

import com.chua.common.support.task.lazy.LazyTaskStats;

/**
 * Lazy 聚合任务运行态视图。
 *
 * @param taskId       任务标识
 * @param plugin       事件插件名（未指定时为 {@code auto}）
 * @param converter    数据转换器名（未指定时为 {@code auto}）
 * @param windowMillis 短窗口毫秒数
 * @param maxRecords   窗口最大唯一记录数
 * @param autoFlush    是否启用定时窗口自动刷新
 * @param closed       是否已关闭
 * @param createdAt    创建时间（毫秒时间戳）
 * @param stats        聚合统计快照
 * @param batchCount   当前保留的批次数量（最近批次优先）
 * @param batchTotal   累计收到的批次总数
 * @author CH
 * @since 4.0.0.52
 */
public record LazyTaskView(
        String taskId,
        String plugin,
        String converter,
        long windowMillis,
        int maxRecords,
        boolean autoFlush,
        boolean closed,
        long createdAt,
        LazyTaskStats stats,
        int batchCount,
        long batchTotal) {
}
