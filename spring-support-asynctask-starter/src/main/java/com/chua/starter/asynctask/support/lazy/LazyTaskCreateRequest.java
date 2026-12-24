package com.chua.starter.asynctask.support.lazy;

/**
 * Lazy 聚合任务创建请求。
 *
 * @param taskId       任务标识（可选，留空自动生成）
 * @param plugin       事件插件名（可选，留空按标准数据自动路由）
 * @param converter    数据转换器名（可选，留空按输入类型自动选择 map/json/bean）
 * @param windowMillis 短窗口毫秒数（可选，默认 500ms）
 * @param maxRecords   窗口最大唯一记录数（可选，默认 10000）
 * @param autoFlush    是否启用定时窗口自动刷新（可选，默认 true）
 * @author CH
 * @since 4.0.0.52
 */
public record LazyTaskCreateRequest(
        String taskId,
        String plugin,
        String converter,
        Long windowMillis,
        Integer maxRecords,
        Boolean autoFlush) {
}
