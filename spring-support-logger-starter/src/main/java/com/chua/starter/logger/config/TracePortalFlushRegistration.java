package com.chua.starter.logger.config;

import com.chua.starter.common.support.log.TraceLogPortal;
import com.chua.starter.trace.filter.MdcHandlerFilter;
import jakarta.annotation.PostConstruct;
import org.springframework.context.annotation.Configuration;

/**
 * 把日志模块的「链路汇聚收口」注册给追踪过滤器。
 *
 * <p>{@link MdcHandlerFilter} 位于 spring-support-trace-starter（不反向依赖 logger）；
 * 请求结束时它回调这里登记的钩子，由本模块 flush 该 traceId 的汇聚块。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Configuration
public class TracePortalFlushRegistration {

    /**
     * 注册收口钩子（幂等覆盖，多实例无害）。
     */
    @PostConstruct
    public void register() {
        MdcHandlerFilter.setFlusher(TraceLogPortal::flushCurrent);
    }
}
