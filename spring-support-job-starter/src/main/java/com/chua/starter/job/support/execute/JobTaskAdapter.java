package com.chua.starter.job.support.execute;

import com.chua.asynctask.TaskEngine;
import com.chua.asynctask.exception.TaskException;
import com.chua.asynctask.runtime.OnConflict;
import com.chua.asynctask.runtime.TaskSpec;
import com.chua.asynctask.spi.TaskHandler;
import com.chua.asynctask.spi.TaskResult;
import com.chua.starter.job.support.handler.JobDispatchContext;
import com.chua.starter.job.support.handler.JobHandler;
import com.chua.starter.job.support.handler.JobHandlerFactory;
import com.chua.starter.job.support.log.JobLogEvent;
import com.chua.starter.job.support.log.JobLogHelper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;

/**
 * job 到异步任务底座（asynctask）的适配器。
 *
 * <p>调度器的执行入口从「自己拉线程池跑 handler」改为「提交一个 {@link TaskSpec}」：
 * 超时、中断、日志收集、并发互斥这些执行期能力统一由底座提供，
 * 调度侧只保留「何时跑」与「跑完把结果落 {@code sys_job_log}」。</p>
 *
 * <p>约束：底座只做执行，不懂 cron / 选主 / misfire。处理器仍是原来的
 * {@link JobHandler}，通过 {@link JobHandlerFactory} 按名解析，存量 {@code @Job}
 * 一行都不用改。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@Slf4j
public class JobTaskAdapter {

    /**
     * 处理器工厂（沿用 job 既有注册表）
     */
    private final JobHandlerFactory factory;

    /**
     * 任务引擎（宿主未装配时为 null，此时回落直跑）
     */
    private final TaskEngine engine;

    /**
     * 构造。
     *
     * @param factory 处理器工厂
     * @param engine  任务引擎提供者（可空）
     */
    public JobTaskAdapter(JobHandlerFactory factory, ObjectProvider<TaskEngine> engine) {
        this.factory = factory;
        this.engine = engine == null ? null : engine.getIfAvailable();
        if (this.engine == null) {
            log.info("[job] 未装配 asynctask 引擎，执行期仍由 JobExecutor 直跑");
        }
    }

    /**
     * 是否走异步任务底座。
     *
     * @return 装配了引擎返回 true
     */
    public boolean available() {
        return engine != null;
    }

    /**
     * 以异步任务方式执行一次 job。
     *
     * <p>互斥键取 job 名：同一 job 上一轮未结束时按 {@code SKIP} 策略跳过，
     * 与原执行器里的 {@code runningJobs} 语义一致。超时取台账的
     * {@code executeTimeout}（秒），0 表示不限。</p>
     *
     * @param jobName       job 名
     * @param manual        是否手动触发
     * @param executeParam  台账执行参数
     * @param timeoutSec    执行超时秒数，0 为不限
     * @return 执行结果
     * @throws Exception 执行失败、超时或取消
     */
    public TaskResult execute(String jobName, boolean manual, String executeParam, int timeoutSec) throws Exception {
        if (engine == null) {
            return runLegacy(jobName, manual, executeParam);
        }
        TaskSpec spec = TaskSpec.builder(new JobHandlerTask(factory, jobName, manual))
                .exclusiveKey("job:" + jobName)
                .onConflict(OnConflict.SKIP)
                .timeout(timeoutSec > 0 ? Duration.ofSeconds(timeoutSec) : null)
                .build();
        return engine.run(spec);
    }

    /**
     * 未装配底座时的直跑（保持历史行为）。
     *
     * @param jobName      job 名
     * @param manual       是否手动
     * @param executeParam 执行参数
     * @return 结果
     * @throws Exception 执行失败
     */
    private TaskResult runLegacy(String jobName, boolean manual, String executeParam) throws Exception {
        JobHandler handler = factory.get(jobName);
        if (handler == null) {
            throw new TaskException("处理器未注册: " + jobName);
        }
        JobDispatchContext.begin(manual, executeParam);
        try {
            handler.execute();
        } finally {
            JobDispatchContext.end();
        }
        String logs = JobLogHelper.getAndClear();
        return new TaskResult(true, null, logs);
    }

    /**
     * 把 job 处理器包装成异步任务处理器。
     *
     * @param factory 处理器工厂
     * @param jobName job 名
     * @param manual  是否手动触发
     * @since 4.0.0.51
     * @author CH
     */
    record JobHandlerTask(JobHandlerFactory factory, String jobName, boolean manual) implements TaskHandler {

        @Override
        public String name() {
            return jobName;
        }

        @Override
        public TaskResult execute(com.chua.asynctask.runtime.TaskContext context) throws Exception {
            JobHandler handler = factory.get(jobName);
            if (handler == null) {
                throw new TaskException("处理器未注册: " + jobName);
            }
            JobDispatchContext.begin(manual, context.param());
            try {
                handler.execute();
            } finally {
                JobDispatchContext.end();
            }
            String logs = JobLogHelper.getAndClear();
            if (logs != null && !logs.isBlank()) {
                logs.lines().forEach(context::log);
            }
            return new TaskResult(true, null, logs);
        }
    }
}
