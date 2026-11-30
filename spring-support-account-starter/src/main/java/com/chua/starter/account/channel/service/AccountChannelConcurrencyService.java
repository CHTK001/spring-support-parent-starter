package com.chua.starter.account.channel.service;

import com.chua.common.support.ai.chat.CallConcurrency;
import com.chua.common.support.ai.chat.ChatClient;
import com.chua.common.support.ai.chat.ConcurrentChatClient;
import com.chua.starter.account.channel.event.ChannelCatalogChangedEvent;
import com.chua.starter.account.channel.event.ChannelRemovedEvent;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.support.AccountChannelLimits;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 账号模块持有的供应商并发状态与准入装饰。
 *
 * <p>并发名额按 {@code provider_id} 共享：同一渠道下的所有模型、Key、同步/异步/流式/Agent
 * 与原生工具调用都落在同一份计数上。状态对象只在进程内有效，改变上限不替换计数，
 * 因此调低上限不会丢失正在执行的调用数。</p>
 *
 * <p>限流数值的唯一解析规则在 {@link AccountChannelLimits}；本类只负责把配置变化同步到
 * 运行态，并把「当前生效上限」以原子读数交给客户端装饰器，避免每次调用都回表。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Service
@RequiredArgsConstructor
public class AccountChannelConcurrencyService {
    /** 渠道目录查询（只读契约）。 */
    private final AccountChannelService channels;
    /** 稳定计数：配置变化只改上限，不替换 in-flight 计数。 */
    private final ConcurrentMap<String, CallConcurrency> states = new ConcurrentHashMap<>();
    /** 每个渠道的实时上限读数，供客户端每次准入时廉价读取。 */
    private final ConcurrentMap<String, AtomicInteger> limits = new ConcurrentHashMap<>();

    /**
     * 用供应商共享状态装饰独立客户端。
     *
     * <p>装饰器保留原客户端的流式 API 与完整同步响应；同步、异步、流式、Agent 与原生
     * 工具调用都在同一处取得名额，并对完成、失败、取消做幂等归还。</p>
     *
     * @param channel 渠道配置（提供标识与限流数值）
     * @param client  独立客户端，生命周期仍由调用方负责
     * @return 带并发准入的客户端
     */
    public ChatClient wrap(SysAccountChannel channel, ChatClient client) {
        CallConcurrency state = state(channel);
        AtomicInteger limit = limits.computeIfAbsent(channel.getProviderId(), ignored -> new AtomicInteger());
        limit.set(state.snapshot().limit());
        return ConcurrentChatClient.wrap(client, state, limit::get);
    }

    /**
     * 全量供应商运行态。
     *
     * <p>会顺带把配置里的最新上限同步到运行态；权限由控制层约束，非管理员不可见。</p>
     *
     * @return 每个渠道一条快照
     */
    public List<Status> statuses() {
        return channels.listAll().stream().map(this::snapshot).toList();
    }

    /**
     * 单个供应商运行态。
     *
     * @param providerId 渠道标识
     * @return 运行态快照
     */
    public Status status(String providerId) {
        return snapshot(channels.requireVisible(providerId));
    }

    /**
     * 生成一致的计数/上限/排队快照。
     *
     * @param channel 渠道配置
     * @return 运行态
     */
    private Status snapshot(SysAccountChannel channel) {
        var snapshot = state(channel).snapshot();
        return new Status(channel.getProviderId(), snapshot.active(), snapshot.limit(), snapshot.waiting(),
                snapshot.limit() == 0, System.currentTimeMillis(), "process");
    }

    /**
     * 取得稳定状态并同步上限。
     *
     * @param channel 渠道配置
     * @return 该渠道的共享状态
     */
    private CallConcurrency state(SysAccountChannel channel) {
        CallConcurrency state = states.computeIfAbsent(channel.getProviderId(), ignored -> new CallConcurrency());
        int value = AccountChannelLimits.resolve(channel.getExtra()).concurrency();
        state.limit(value);
        AtomicInteger limit = limits.get(channel.getProviderId());
        if (limit != null) {
            limit.set(value);
        }
        return state;
    }

    /**
     * 配置提交后唤醒等待者并刷新上限；不重建计数。
     *
     * @param event 渠道目录变更
     */
    @TransactionalEventListener(fallbackExecution = true)
    public void refresh(ChannelCatalogChangedEvent event) {
        if (states.isEmpty()) {
            return;
        }
        for (SysAccountChannel channel : channels.listAll()) {
            if (states.containsKey(channel.getProviderId())) {
                state(channel);
            }
        }
    }

    /**
     * 删除渠道时只丢弃状态，正在执行的调用仍以各自持有的客户端完成。
     *
     * @param event 渠道删除快照
     */
    @EventListener
    public void removed(ChannelRemovedEvent event) {
        if (event.providerId() == null) {
            return;
        }
        states.remove(event.providerId());
        limits.remove(event.providerId());
    }

    /**
     * 供应商运行态。
     *
     * @param providerId  渠道标识
     * @param active      已取得名额的调用数
     * @param limit       当前生效上限；0 表示不限
     * @param waiting     在客户端边界排队等待的调用数
     * @param unlimited   是否未配置上限
     * @param observedAt  快照时间戳（毫秒）
     * @param scope       计数口径，{@code process} 表示只覆盖当前 JVM
     */
    public record Status(String providerId, int active, int limit, int waiting,
                         boolean unlimited, long observedAt, String scope) {
    }
}
