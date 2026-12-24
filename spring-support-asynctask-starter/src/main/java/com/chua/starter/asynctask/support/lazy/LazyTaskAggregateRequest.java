package com.chua.starter.asynctask.support.lazy;

/**
 * 一次性 Lazy 聚合请求：不创建常驻任务，直接对输入做一次去重排序聚合。
 *
 * @param plugin       事件插件名（可选，留空自动路由）
 * @param converter    数据转换器名（可选，留空按输入类型自动选择）
 * @param windowMillis 短窗口毫秒数（可选，默认 500ms）
 * @param maxRecords   窗口最大唯一记录数（可选，默认 10000）
 * @param data         原始输入（单条或数组/集合）
 * @author CH
 * @since 4.0.0.52
 */
public record LazyTaskAggregateRequest(
        String plugin,
        String converter,
        Long windowMillis,
        Integer maxRecords,
        Object data) {
}
