package com.chua.starter.server.support.schedule;

import com.chua.starter.server.support.config.ServerAutoConfiguration;
import com.chua.starter.server.support.mapper.MsServerProjectMapper;
import com.chua.starter.server.support.service.ReleaseService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 有排期契约实现时装配发布业务；业务持久层始终归 server 自身管理。
 *
 * @author CH
 * @since 4.0.0.51
 */
@AutoConfiguration(after = ServerAutoConfiguration.class)
@ConditionalOnBean(ReleaseTaskScheduler.class)
public class ReleaseScheduleAutoConfiguration {

    /**
     * 创建发布排期业务服务，允许宿主提供自定义实现。
     *
     * @param scheduler 排期适配
     * @param projectMapper 项目台账
     * @param releaseService 发布服务
     * @return 发布排期服务
     */
    @Bean
    @ConditionalOnMissingBean(ReleaseScheduleService.class)
    public ReleaseScheduleService releaseScheduleService(ReleaseTaskScheduler scheduler,
                                                         MsServerProjectMapper projectMapper,
                                                         ReleaseService releaseService) {
        return new ReleaseScheduleServiceImpl(scheduler, projectMapper, releaseService);
    }
}
