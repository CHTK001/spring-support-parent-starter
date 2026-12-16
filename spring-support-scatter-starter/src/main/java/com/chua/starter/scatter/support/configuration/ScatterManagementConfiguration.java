package com.chua.starter.scatter.support.configuration;

import com.chua.common.support.scatter.Scatter;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.scatter.support.controller.ScatterAdminController;
import com.chua.starter.scatter.support.controller.ScatterManagementController;
import com.chua.starter.scatter.support.event.ScatterMemberEventBridge;
import com.chua.starter.scatter.support.event.ScatterMemberEventHistory;
import com.chua.starter.scatter.support.filter.SelfBalanceFilter;
import com.chua.starter.scatter.support.metrics.ScatterMetrics;
import com.chua.starter.scatter.support.properties.ScatterProperties;
import com.chua.starter.scatter.support.runtime.ScatterRuntimeState;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * scatter 管理面装配：只读状态端点 + 成员变更事件桥。
 *
 * <p>条件：{@code plugin.scatter.enabled=true}（由外层 {@link ScatterConfiguration} 门控）
 * 且 {@code plugin.scatter.management.enabled=true}，同时宿主为 Servlet Web 应用。
 * 缺省不装配——不注册任何 Controller、不订阅任何事件，对宿主零影响。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = ScatterProperties.PREFIX + ".management", name = "enabled", havingValue = "true", matchIfMissing = true)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class ScatterManagementConfiguration {

    /**
     * 成员变更事件历史（管理面只读时间线的来源）。
     *
     * @return 事件历史
     */
    @Bean
    public ScatterMemberEventHistory scatterMemberEventHistory() {
        return new ScatterMemberEventHistory();
    }

    /**
     * 只读管理端点：{@code GET /scatter/status|members|pool}。
     *
     * @param scatter    scatter 聚合入口
     * @param spec       节点规格
     * @param properties scatter 配置
     * @param metrics    self-balance 转发统计
     * @param state      运行期状态（可为 {@code null}）
     * @param history    事件历史（可为 {@code null}）
     * @return 管理端点控制器
     */
    @Bean
    public ScatterManagementController scatterManagementController(Scatter scatter,
                                                                   ScatterConfiguration.ScatterNodeSpec spec,
                                                                   ScatterProperties properties,
                                                                   ScatterMetrics metrics,
                                                                   ScatterRuntimeState state,
                                                                   ScatterMemberEventHistory history,
                                                                   ObjectProvider<SelfBalanceFilter> filterProvider) {
        return new ScatterManagementController(scatter, spec, properties, metrics, state, history, filterProvider);
    }

    /**
     * 运行期控制端点（排空/恢复、策略热切换、权重调整）：仅 {@code plugin.scatter.management.write-enabled=true} 时装配。
     *
     * @param scatter        scatter 聚合入口
     * @param spec           节点规格
     * @param properties     scatter 配置
     * @param state          运行期状态
     * @param metrics        转发统计
     * @param authService    鉴权服务（可选，宿主提供时写端点要求已认证）
     * @param history        事件历史
     * @param filterProvider Filter 提供器（取熔断重置）
     * @return 写操作端点控制器
     */
    @Bean
    @ConditionalOnProperty(prefix = ScatterProperties.PREFIX + ".management", name = "write-enabled", havingValue = "true")
    public ScatterAdminController scatterAdminController(Scatter scatter,
                                                         ScatterConfiguration.ScatterNodeSpec spec,
                                                         ScatterProperties properties,
                                                         ScatterRuntimeState state,
                                                         ScatterMetrics metrics,
                                                         ObjectProvider<AuthService> authService,
                                                         ScatterMemberEventHistory history,
                                                         ObjectProvider<SelfBalanceFilter> filterProvider) {
        return new ScatterAdminController(scatter, spec, properties, state, metrics,
                authService.getIfAvailable(), history, filterProvider);
    }

    /**
     * 成员变更事件桥：把 utils 层回调转成 Spring 事件并写入历史（发现实现不支持订阅时只记日志）。
     *
     * @param scatter   scatter 聚合入口
     * @param publisher Spring 事件发布器
     * @param history   事件历史
     * @param managementController 管理端点控制器（SSE 广播目标，经 ObjectProvider 延迟取，避免成环）
     * @return 事件桥
     */
    @Bean
    public ScatterMemberEventBridge scatterMemberEventBridge(Scatter scatter, ApplicationEventPublisher publisher,
                                                               ScatterMemberEventHistory history,
                                                               ObjectProvider<ScatterManagementController> managementController) {
        return new ScatterMemberEventBridge(scatter, publisher, history,
                event -> {
                    ScatterManagementController controller = managementController.getIfAvailable();
                    if (controller != null) {
                        controller.broadcastEvent(event);
                    }
                });
    }
}
