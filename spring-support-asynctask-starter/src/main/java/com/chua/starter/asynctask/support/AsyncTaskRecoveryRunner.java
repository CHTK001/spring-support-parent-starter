package com.chua.starter.asynctask.support;

import com.chua.asynctask.TaskEngine;
import com.chua.asynctask.runtime.TaskState;
import com.chua.asynctask.store.TaskSnapshot;
import com.chua.asynctask.store.TaskStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

import java.util.List;

/**
 * 启动恢复：把上一个进程留下的任务收口。
 *
 * <p>两类处理：</p>
 * <ol>
 *   <li>{@code RUNNING} → 标 {@code FAILED("节点重启")}：进程重启时这些执行一定已经中断，
 *       留着 RUNNING 会永远占着「运行中」的视图。</li>
 *   <li>{@code QUEUED}（含延迟未到点）→ 按原 taskId 与链路重新入队：延迟任务用
 *       绝对 {@code planAt} 计算剩余时间，已过点则立即执行。</li>
 * </ol>
 *
 * <p>处理器没注册的记录（比如模块被移除）跳过并告警，不让恢复整体失败。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@Slf4j
public class AsyncTaskRecoveryRunner implements ApplicationRunner {

    /**
     * 单轮恢复上限（防止历史积压拖慢启动）
     */
    private static final int BATCH = 1000;

    /**
     * 任务引擎
     */
    private final TaskEngine engine;

    /**
     * 台账提供者（宿主没接台账时为空，恢复整体跳过）
     */
    private final org.springframework.beans.factory.ObjectProvider<TaskStore> storeProvider;

    /**
     * 构造。
     *
     * @param engine        任务引擎
     * @param storeProvider 台账提供者
     */
    public AsyncTaskRecoveryRunner(TaskEngine engine, org.springframework.beans.factory.ObjectProvider<TaskStore> storeProvider) {
        this.engine = engine;
        this.storeProvider = storeProvider;
    }

    @Override
    public void run(ApplicationArguments args) {
        TaskStore store = storeProvider.getIfAvailable();
        if (store == null) {
            return;
        }
        int interrupted = 0;
        List<TaskSnapshot> running = store.findByState(TaskState.RUNNING, BATCH);
        for (TaskSnapshot snapshot : running) {
            try {
                store.update(snapshot.withState(TaskState.FAILED, "节点重启，执行已中断", System.currentTimeMillis()));
                interrupted++;
            } catch (Throwable error) {
                log.warn("[asynctask] 恢复清理失败 task={} cause={}", snapshot.taskId(), error.getMessage());
            }
        }
        int resumed = 0;
        List<TaskSnapshot> queued = store.findByState(TaskState.QUEUED, BATCH);
        for (TaskSnapshot snapshot : queued) {
            if (engine.resume(snapshot)) {
                resumed++;
            }
        }
        if (interrupted > 0 || resumed > 0) {
            log.info("[asynctask] 启动恢复完成 interrupted={} resumed={}", interrupted, resumed);
        }
    }
}
