package com.chua.starter.asynctask.support.lazy;

import com.chua.common.support.task.lazy.LazyRecord;

import java.util.List;

/**
 * Lazy 聚合任务输出批次视图（窗口到期、手动 flush、溢出轮转或关闭时产生）。
 *
 * @param seq        批次序号（从 1 递增）
 * @param capturedAt 批次捕获时间（毫秒时间戳）
 * @param records    批次内按事件时间排序的唯一记录
 * @author CH
 * @since 4.0.0.52
 */
public record LazyTaskBatchView(
        long seq,
        long capturedAt,
        List<LazyRecord> records) {
}
