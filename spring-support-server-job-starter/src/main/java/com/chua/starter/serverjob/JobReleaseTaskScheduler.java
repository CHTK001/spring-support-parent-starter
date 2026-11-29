package com.chua.starter.serverjob;

import com.chua.starter.job.support.dispatch.JobRuntime;
import com.chua.starter.job.support.dispatch.JobSpec;
import com.chua.starter.job.support.handler.JobDispatchContext;
import com.chua.starter.job.support.handler.JobHandler;
import com.chua.starter.job.support.handler.JobHandlerFactory;
import com.chua.starter.job.support.operate.JobOperator;
import com.chua.starter.server.support.schedule.ReleaseTaskScheduler;
import lombok.RequiredArgsConstructor;

import java.util.List;

/**
 * 发布排期与 job 引擎之间的类型适配，不访问发布持久层或实现发布规则。
 *
 * @author CH
 * @since 4.0.0.51
 */
@RequiredArgsConstructor
public class JobReleaseTaskScheduler implements ReleaseTaskScheduler {

    private final JobOperator jobOperator;

    @Override
    public void register(Handler handler) {
        JobHandlerFactory.getInstance().register(new JobHandler() {
            @Override
            public String name() {
                return handler.name();
            }

            @Override
            public String desc() {
                return handler.desc();
            }

            @Override
            public void execute() {
                handler.execute(JobDispatchContext.param());
            }
        });
    }

    @Override
    public void deregister(String jobKey) {
        JobHandlerFactory.getInstance().deregister(jobKey);
    }

    @Override
    public boolean declare(Task task) {
        JobSpec spec = new JobSpec();
        spec.setJobNo(task.jobKey());
        spec.setJobKey(task.jobKey());
        spec.setJobName(task.jobName());
        spec.setGroup(task.group());
        spec.setEnabled(true);
        spec.setExecuteParam(task.parameter());
        spec.setDispatchMode(JobSpec.DISPATCH_LOCAL);
        spec.setGlueType(JobSpec.GLUE_BEAN);
        spec.setMisfireStrategy(JobSpec.MISFIRE_DO_NOTHING);
        spec.setConcurrentPolicy(JobSpec.CONCURRENT_SKIP);
        spec.setAuthor(task.author());
        spec.setScheduleType(JobSpec.TYPE_CRON);
        spec.setScheduleTime(task.cron());
        spec.setDesc(task.description());
        return jobOperator.declare(spec);
    }

    @Override
    public boolean remove(String jobKey) {
        return jobOperator.remove(jobKey);
    }

    @Override
    public List<TaskState> list(String group) {
        List<JobRuntime> jobs = jobOperator.list(group);
        return jobs == null ? null : jobs.stream().map(this::state).toList();
    }

    @Override
    public TaskState runtime(String jobKey) {
        return state(jobOperator.runtime(jobKey));
    }

    private TaskState state(JobRuntime runtime) {
        return runtime == null ? null : new TaskState(runtime.getJobKey(), runtime.getNextFireMs(),
                runtime.getLastFireMs(), runtime.isEnabled());
    }
}
