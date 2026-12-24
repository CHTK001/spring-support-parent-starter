package com.chua.starter.asynctask.support.lazy;

import com.chua.common.support.task.lazy.LazyRecord;
import com.chua.common.support.task.lazy.LazyTaskStats;

import java.util.List;

/**
 * Lazy 聚合任务窗口记录视图（peek / flush 返回）。
 *
 * @param taskId  任务标识
 * @param records 按事件时间升序（同时间按到达顺序）的唯一记录
 * @param stats   聚合统计快照
 * @author CH
 * @since 4.0.0.52
 */
public record LazyTaskRecordsView(
        String taskId,
        List<LazyRecord> records,
        LazyTaskStats stats) {
}
