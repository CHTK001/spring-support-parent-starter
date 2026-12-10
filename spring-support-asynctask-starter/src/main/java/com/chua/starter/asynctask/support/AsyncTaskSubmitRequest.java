package com.chua.starter.asynctask.support;

/**
 * 通用任务提交请求（运维/控制台用；业务模块建议各自封装自己的提交入口）。
 *
 * @param handler            处理器名
 * @param scriptType         脚本引擎名（与 handler 二选一）
 * @param scriptSource       脚本正文
 * @param param              业务参数
 * @param delayMs            延迟毫秒，空或 0 表示立即执行
 * @param timeoutMs          单轮超时毫秒，空或 0 表示不限
 * @param replay             重播次数，空为 1
 * @param exclusiveKey       互斥键，空表示不互斥
 * @param skipOnConflict     互斥冲突时是否跳过（true=SKIPPED，false=拒绝）
 * @param idempotencyKey     幂等键，空表示不查重
 * @param handlerConcurrency 单处理器并发上限，空或 0 表示不限
 * @param nextTaskId         成功后派发的下一个处理器名
 * @param pipelineId         过滤器链标识
 * @param ownerUserId        提交人
 * @since 4.0.0.51
 * @author CH
 */
public record AsyncTaskSubmitRequest(
        String handler,
        String scriptType,
        String scriptSource,
        String param,
        Long delayMs,
        Long timeoutMs,
        Integer replay,
        String exclusiveKey,
        Boolean skipOnConflict,
        String idempotencyKey,
        Integer handlerConcurrency,
        String nextTaskId,
        String pipelineId,
        Long ownerUserId) {
}
