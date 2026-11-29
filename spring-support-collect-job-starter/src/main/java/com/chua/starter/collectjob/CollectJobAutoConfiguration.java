package com.chua.starter.collectjob;

import com.chua.starter.collect.configuration.CollectScheduleConfiguration;
import com.chua.starter.collect.schedule.CollectFlowSchedulePort;
import com.chua.starter.collect.service.CollectExecutionService;
import com.chua.starter.collectjob.notify.CollectJobEmailAlarmNotifier;
import com.chua.starter.collectjob.notify.CollectJobWebhookAlarmNotifier;
import com.chua.starter.job.support.JobAutoConfiguration;
import com.chua.starter.job.support.operate.JobOperator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * 采集调度扩展先于核心兜底装配，包名独立于采集核心的组件扫描范围。
 */
@AutoConfiguration(after = JobAutoConfiguration.class, before = CollectScheduleConfiguration.class)
@ConditionalOnProperty(prefix = "plugin.collect", name = "enable", havingValue = "true", matchIfMissing = true)
@ConditionalOnBean(JobOperator.class)
@Import({CollectSelfCheckJob.class, CollectJobEmailAlarmNotifier.class, CollectJobWebhookAlarmNotifier.class})
public class CollectJobAutoConfiguration {

    /**
     * @param jobOperator 调度台账入口
     * @param executionServiceProvider 采集执行服务，派发时延迟取用
     * @return 保持原登记、派发与移除顺序的排期实现
     */
    @Bean
    @ConditionalOnMissingBean(CollectFlowSchedulePort.class)
    public CollectFlowSchedulePort collectFlowSchedulePort(JobOperator jobOperator,
            ObjectProvider<CollectExecutionService> executionServiceProvider) {
        return new JobFlowSchedulePort(jobOperator, executionServiceProvider);
    }
}
