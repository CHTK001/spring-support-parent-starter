package com.chua.starter.job.support.engine;

import com.chua.common.support.lang.code.PageResult;
import com.chua.starter.job.support.dispatch.JobQuery;
import com.chua.starter.job.support.dispatch.JobRuntime;
import com.chua.starter.job.support.dispatch.JobSpec;
import com.chua.starter.job.support.operate.JobOperator;
import lombok.RequiredArgsConstructor;

import java.util.List;
import java.util.Set;

/**
 * 本地引擎适配器：包装既有 {@link JobOperator}，行为完全不变。
 *
 * <p>现有调度链路（LeaderLoop + JobRepository + JobSyncBus + JobExecutor）不感知
 * {@link JobEngine} 的存在，避免为了抽象而重写一遍已验证的执行链路。
 * 本类只做门面委托，保证 {@code plugin.job.engine=local}（缺省）时与历史行为逐字节一致。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@RequiredArgsConstructor
public class LocalJobEngine implements JobEngine {

    /**
     * 引擎名（与 {@code plugin.job.engine} 的缺省值一致）
     */
    public static final String NAME = "local";

    /**
     * 现有任务操作门面
     */
    private final JobOperator delegate;

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public JobEngineCapabilities capabilities() {
        return new JobEngineCapabilities(
                Set.of(JobExecutionMode.STANDALONE.name()),
                false,      // 无工作流
                false,      // 无广播
                false,      // 无 MapReduce
                false,      // 无实例级 stop
                false,      // 无实例级 retry
                false,      // 无 Worker 治理
                false       // 无在线日志
        );
    }

    @Override
    public boolean declare(JobSpec spec) {
        return delegate.declare(spec);
    }

    @Override
    public boolean updateSchedule(String jobKey, String scheduleType, String scheduleTime) {
        return delegate.updateSchedule(jobKey, scheduleType, scheduleTime);
    }

    @Override
    public boolean changeStatus(String jobKey, boolean enabled) {
        return delegate.changeStatus(jobKey, enabled);
    }

    @Override
    public boolean trigger(String jobKey) {
        return delegate.trigger(jobKey);
    }

    @Override
    public boolean remove(String jobKey) {
        return delegate.remove(jobKey);
    }

    @Override
    public JobRuntime runtime(String jobKey) {
        return delegate.runtime(jobKey);
    }

    @Override
    public List<JobRuntime> list(String group) {
        return delegate.list(group);
    }

    @Override
    public PageResult<JobRuntime> page(JobQuery query) {
        return delegate.page(query);
    }
}
