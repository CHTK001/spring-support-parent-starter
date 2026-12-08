package com.chua.starter.collect.configuration;

import com.chua.starter.collect.schedule.CollectFlowSchedulePort;
import com.chua.starter.collect.schedule.LocalOnlyFlowSchedulePort;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 采集核心的排期端口兜底。
 *
 * <p>排期适配先注册中立契约，本配置只在契约缺失时提供本地实现。流程仍可设计、
 * 手动执行和查询结果；job 关闭时启用定时排期会得到明确的能力未开放提示。</p>
 *
 * @author CH
 * @since 4.0.0.42
 */
@AutoConfiguration(after = CollectAutoConfiguration.class)
public class CollectScheduleConfiguration {

    /**
     * 契约缺失时提供本地兜底。
     *
     * @return 排期端口
     */
    @Bean
    @ConditionalOnMissingBean(CollectFlowSchedulePort.class)
    public CollectFlowSchedulePort collectFlowSchedulePort() {
        return new LocalOnlyFlowSchedulePort();
    }
}
