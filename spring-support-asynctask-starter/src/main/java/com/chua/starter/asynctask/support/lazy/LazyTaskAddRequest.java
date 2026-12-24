package com.chua.starter.asynctask.support.lazy;

/**
 * Lazy 聚合任务投递数据请求。
 *
 * <p>{@code data} 可以是单条原始输入（Map / JSON 文本 / Bean）或原始输入数组/集合；
 * 数组/集合按元素逐条交给 Lazy 任务处理。</p>
 *
 * @param data 原始输入（单条或数组/集合）
 * @author CH
 * @since 4.0.0.52
 */
public record LazyTaskAddRequest(Object data) {
}
