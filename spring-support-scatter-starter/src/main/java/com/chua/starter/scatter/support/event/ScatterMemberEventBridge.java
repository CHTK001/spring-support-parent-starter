package com.chua.starter.scatter.support.event;

import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.network.discovery.Event;
import com.chua.common.support.network.discovery.ServiceDiscoveryListener;
import com.chua.common.support.scatter.Scatter;
import com.chua.common.support.scatter.ScatterServiceDiscovery;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 把 utils 层 scatter 的成员变更回调桥接为 Spring 事件。
 *
 * <p>仅在 {@code plugin.scatter.management.enabled=true} 时由
 * {@code ScatterManagementConfiguration} 装配；发现实现不支持订阅时只记日志、不产生事件，
 * 不伪造任何变更通知。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
public class ScatterMemberEventBridge implements ServiceDiscoveryListener, InitializingBean, DisposableBean {

    /**
     * scatter 聚合入口。
     */
    private final Scatter scatter;

    /**
     * Spring 事件发布器。
     */
    private final ApplicationEventPublisher publisher;

    /**
     * 是否已成功订阅（决定销毁时是否需要退订）。
     */
    private boolean subscribed;

    /**
     * 事件历史（管理面只读视图）；为空表示不记录。
     */
    private final ScatterMemberEventHistory history;

    /**
     * SSE 广播回调（新事件记录后推送给管理面订阅者；可为空）。
     */
    private final java.util.function.Consumer<ScatterMemberEvent> broadcaster;

    /**
     * 构造方法。
     *
     * @param scatter   scatter 聚合入口
     * @param publisher Spring 事件发布器
     */
    public ScatterMemberEventBridge(Scatter scatter, ApplicationEventPublisher publisher) {
        this(scatter, publisher, null);
    }

    /**
     * 构造方法（带历史记录）。
     *
     * @param scatter   scatter 聚合入口
     * @param publisher Spring 事件发布器
     * @param history   事件历史（可为 {@code null}）
     */
    public ScatterMemberEventBridge(Scatter scatter, ApplicationEventPublisher publisher,
                                     ScatterMemberEventHistory history) {
        this(scatter, publisher, history, null);
    }

    /**
     * 构造方法（带历史记录与 SSE 广播）。
     *
     * @param scatter     scatter 聚合入口
     * @param publisher   Spring 事件发布器
     * @param history     事件历史（可为 {@code null}）
     * @param broadcaster SSE 广播回调（可为 {@code null}）
     */
    public ScatterMemberEventBridge(Scatter scatter, ApplicationEventPublisher publisher,
                                     ScatterMemberEventHistory history,
                                     java.util.function.Consumer<ScatterMemberEvent> broadcaster) {
        this.scatter = scatter;
        this.publisher = publisher;
        this.history = history;
        this.broadcaster = broadcaster;
    }

    /**
     * 装配完成后订阅本服务分组的成员变更事件。
     */
    @Override
    public void afterPropertiesSet() {
        try {
            ScatterServiceDiscovery discovery = scatter.discovery();
            if (discovery == null) {
                log.info("[Scatter] 发现实例为空，成员事件桥不启用");
                return;
            }
            if (!discovery.isSupportSubscribe()) {
                log.info("[Scatter] 当前发现实现不支持订阅，成员事件桥不启用");
                return;
            }
            discovery.subscribe(this);
            subscribed = true;
            log.info("[Scatter] 成员变更事件桥已订阅: servicePath={}",
                    discovery.getSetting() == null ? "" : discovery.getSetting().getServicePath());
        } catch (Exception e) {
            log.info("[Scatter] 成员事件订阅失败，事件桥不启用: {}", e.getMessage());
        }
    }

    /**
     * 把 utils 层回调转成 Spring 事件。
     *
     * @param serverName 服务分组（发现路径）
     * @param discovery  变更后的成员条目
     * @param event      变更类型
     */
    @Override
    public void listen(String serverName, Discovery discovery, Event event) {
        if (discovery == null || event == null) {
            return;
        }
        try {
            if (history != null) {
                history.record(serverName, event, discovery);
            }
            ScatterMemberEvent published = new ScatterMemberEvent(serverName, event, discovery, System.currentTimeMillis());
            publisher.publishEvent(published);
            if (broadcaster != null) {
                try {
                    broadcaster.accept(published);
                } catch (Exception ignored) {
                    // SSE 广播失败不影响事件发布与历史记录
                }
            }
        } catch (Exception e) {
            log.debug("[Scatter] 发布成员事件失败: {}", e.getMessage());
        }
    }

    /**
     * 销毁时退订，避免监听器残留在发现实例上。
     */
    @Override
    public void destroy() {
        if (!subscribed) {
            return;
        }
        try {
            scatter.discovery().unsubscribe(this);
        } catch (Exception e) {
            log.debug("[Scatter] 成员事件退订失败: {}", e.getMessage());
        } finally {
            subscribed = false;
        }
    }
}
