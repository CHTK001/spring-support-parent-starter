package com.chua.starter.account.channel.service;

import com.chua.common.support.ai.chat.CallConcurrency;
import com.chua.common.support.ai.chat.ChatClient;
import com.chua.common.support.ai.chat.ConcurrentChatClient;
import com.chua.starter.account.channel.event.ChannelCatalogChangedEvent;
import com.chua.starter.account.channel.store.SysAccountChannel;
import com.chua.starter.account.channel.support.AccountChannelLimits;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Account-owned provider limit resolution and process-local shared runtime state. */
@Service
@RequiredArgsConstructor
public class AccountChannelConcurrencyService {
    /** Channel query contract; no model/key/owner partition is added to the provider budget. */
    private final AccountChannelService channels;
    /** Stable state survives configuration changes and new client instances. */
    private final ConcurrentMap<String, CallConcurrency> states = new ConcurrentHashMap<>();

    /** @param channel provider @param client independently owned client @return admission-decorated client */
    public ChatClient wrap(SysAccountChannel channel, ChatClient client) {
        CallConcurrency state = state(channel);
        return ConcurrentChatClient.wrap(client, state,
                () -> AccountChannelLimits.resolve(channels.require(channel.getProviderId()).getExtra()).concurrency());
    }

    /** @return current process snapshots; transport/API enforces administrator permission */
    public List<Status> statuses() {
        return channels.listAll().stream().map(this::snapshot).toList();
    }

    /** @param providerId provider identifier @return visible provider runtime snapshot */
    public Status status(String providerId) {
        return snapshot(channels.requireVisible(providerId));
    }

    /** @param channel provider configuration @return coherent counter/limit/queue state */
    private Status snapshot(SysAccountChannel channel) {
        var snapshot = state(channel).snapshot();
        return new Status(channel.getProviderId(), snapshot.active(), snapshot.limit(), snapshot.waiting(),
                snapshot.limit() == 0, System.currentTimeMillis(), "process");
    }

    /** @param channel provider configuration @return stable refreshed state */
    private CallConcurrency state(SysAccountChannel channel) {
        CallConcurrency state = states.computeIfAbsent(channel.getProviderId(), ignored -> new CallConcurrency());
        state.limit(AccountChannelLimits.resolve(channel.getExtra()).concurrency());
        return state;
    }

    /** Wake existing waiters after a committed limit change without replacing counters. @param event catalog change */
    @TransactionalEventListener(fallbackExecution = true)
    public void refresh(ChannelCatalogChangedEvent event) {
        if (states.isEmpty()) return;
        for (SysAccountChannel channel : channels.listAll()) {
            if (states.containsKey(channel.getProviderId())) state(channel);
        }
    }

    /** @param providerId provider @param active in-flight calls @param limit effective limit
     * @param waiting queued calls @param unlimited no configured cap @param observedAt epoch milliseconds
     * @param scope counters cover this JVM, not a distributed cluster */
    public record Status(String providerId, int active, int limit, int waiting,
                         boolean unlimited, long observedAt, String scope) { }
}
