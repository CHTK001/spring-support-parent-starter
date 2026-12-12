package com.chua.starter.scatter.support.runtime;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 手动同步任务状态（本进程视角，单任务忙闲）。
 *
 * <p>手动触发发现轮改为后台执行：受理端点立即返回 {@code taskId} 与状态，
 * 实际轮次在独立线程跑，避免请求线程被整轮发现阻塞超时。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
public class ScatterSyncState {

    /**
     * 任务号生成器。
     */
    private final AtomicLong sequence = new AtomicLong();

    /**
     * 当前/最近任务（null 表示尚未触发）。
     */
    private final AtomicReference<Task> current = new AtomicReference<>();

    /**
     * 受理一次手动同步（已有运行中任务则返回其号，不重复提交）。
     *
     * @return 任务视图
     */
    public Task submit() {
        Task existing = current.get();
        if (existing != null && existing.isRunning()) {
            return existing;
        }
        Task created = new Task(sequence.incrementAndGet(), "RUNNING", System.currentTimeMillis(), 0L, -1L, null);
        current.set(created);
        return created;
    }

    /**
     * 当前任务视图（尚未触发返回 null）。
     *
     * @return 当前任务或 null
     */
    public Task current() {
        return current.get();
    }

    /**
     * 标记任务完成。
     *
     * @param taskId 任务号
     * @param rounds  完成后的累计轮次
     */
    public void complete(long taskId, long rounds) {
        Task existing = current.get();
        if (existing != null && existing.taskId() == taskId) {
            current.set(new Task(taskId, "DONE", existing.startedAtMillis(),
                    System.currentTimeMillis(), rounds, null));
        }
    }

    /**
     * 标记任务失败。
     *
     * @param taskId 任务号
     * @param error  失败摘要
     */
    public void fail(long taskId, String error) {
        Task existing = current.get();
        if (existing != null && existing.taskId() == taskId) {
            current.set(new Task(taskId, "FAILED", existing.startedAtMillis(),
                    System.currentTimeMillis(), -1L, error));
        }
    }

    /**
     * 同步任务视图。
     *
     * @param taskId          任务号
     * @param state           RUNNING / DONE / FAILED
     * @param startedAtMillis 受理时刻
     * @param finishedAtMillis 结束时刻（运行中为 0）
     * @param discoveryRounds 完成后的累计轮次（未完成为 -1）
     * @param error           失败摘要（成功为 null）
     */
    public record Task(long taskId, String state, long startedAtMillis, long finishedAtMillis,
                       long discoveryRounds, String error) {

        /**
         * 是否运行中。
         *
         * @return true 表示运行中
         */
        public boolean isRunning() {
            return "RUNNING".equals(state);
        }
    }
}
