package com.chua.starter.lowcode.configuration;

import com.chua.starter.lowcode.controller.LowcodePageController;
import com.chua.starter.lowcode.model.LowcodeRetention;
import com.chua.starter.lowcode.service.LowcodePageService;
import com.chua.starter.lowcode.store.LowcodePageStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigureAfter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnSingleCandidate;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

import javax.sql.DataSource;

/**
 * 低代码页面搭建自动装配。
 *
 * <p>引入依赖即生效（{@code plugin.lowcode.enabled} 缺省 true）：宿主存在单一
 * {@link DataSource} 时装配 JDBC 存储、业务与管理端点；没有数据源时整块跳过并给出
 * 明确告警——低代码页面必须落库，内存态在重启后会丢失，不能静默降级成「看起来能用」。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@AutoConfiguration
@AutoConfigureAfter(name = {
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.JndiDataSourceAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.XADataSourceAutoConfiguration"
})
@ConditionalOnProperty(prefix = "plugin.lowcode", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LowcodeAutoConfiguration {

    /**
     * 页面存储：构造时建表（幂等）。
     *
     * @param dataSource 宿主数据源
     * @return 存储
     */
    @Bean
    @ConditionalOnMissingBean(LowcodePageStore.class)
    @ConditionalOnSingleCandidate(DataSource.class)
    public LowcodePageStore lowcodePageStore(DataSource dataSource) {
        log.info("[lowcode] 装配页面存储（表 sys_lowcode_page）");
        return new LowcodePageStore(dataSource);
    }

    /**
     * 页面业务。
     *
     * @param store       页面存储
     * @param environment 环境（读取快照保留策略）
     * @return 业务
     */
    @Bean
    @ConditionalOnMissingBean(LowcodePageService.class)
    @ConditionalOnSingleCandidate(DataSource.class)
    public LowcodePageService lowcodePageService(LowcodePageStore store, Environment environment) {
        LowcodeRetention retention = new LowcodeRetention(
                environment.getProperty("plugin.lowcode.retention.max-versions-per-page", Integer.class, 20),
                environment.getProperty("plugin.lowcode.retention.max-age-days", Integer.class, 180));
        log.info("[lowcode] 快照保留策略: 每页 {} 个版本 / {} 天", retention.maxVersionsPerPage(), retention.maxAgeDays());
        return new LowcodePageService(store, retention);
    }

    /**
     * 页面管理端点：{@code plugin.lowcode.enabled=true}（缺省）且存在数据源时装配。
     *
     * @param pageService 页面业务
     * @return 端点
     */
    @Bean
    @ConditionalOnMissingBean(LowcodePageController.class)
    @ConditionalOnSingleCandidate(DataSource.class)
    public LowcodePageController lowcodePageController(LowcodePageService pageService) {
        log.info("[lowcode] 已装配管理端点 /v2/lowcode/**");
        return new LowcodePageController(pageService);
    }
}
