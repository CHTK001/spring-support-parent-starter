package com.chua.starter.serverjob;

import com.chua.starter.job.support.JobAutoConfiguration;
import com.chua.starter.job.support.operate.JobOperator;
import com.chua.starter.server.support.schedule.ReleaseScheduleAutoConfiguration;
import com.chua.starter.server.support.schedule.ReleaseTaskScheduler;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 在调度核心注册之后、发布业务条件装配之前提供排期适配。
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration(after = JobAutoConfiguration.class, before = ReleaseScheduleAutoConfiguration.class)
@ConditionalOnBean(JobOperator.class)
public class ServerJobAutoConfiguration {

    /**
     * 提供 job 排期适配，保留用户自定义契约的优先级。
     *
     * @param jobOperator 调度操作契约
     * @return 发布排期适配
     */
    @Bean
    @ConditionalOnMissingBean(ReleaseTaskScheduler.class)
    public ReleaseTaskScheduler releaseTaskScheduler(JobOperator jobOperator) {
        return new JobReleaseTaskScheduler(jobOperator);
    }
}
