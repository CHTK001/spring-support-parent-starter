package com.chua.starter.ai.capability.agent;

import com.chua.common.support.ai.agent.AgentRuntimeStateProvider;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Application-owned retention for native runtime resources.
 *
 * <p>A resource is exclusive while leased. Callers which retain a resource after
 * releasing its lease return it to the idle pool; unretained resources are closed
 * immediately. Idle resources are expired periodically and the pool is bounded.</p>
 */
@Service
public final class AgentRuntimeResourceRegistry implements AutoCloseable, DisposableBean {

    private static final Logger LOGGER = LoggerFactory.getLogger(AgentRuntimeResourceRegistry.class);
    private final int maximumResources;
    private final long idleNanos;
    private final Map<ResourceKey, Entry> entries = new LinkedHashMap<>();
    private boolean closed;

    /** @param maximumResources maximum number of retained native resources @param idleSeconds idle retention seconds */
    public AgentRuntimeResourceRegistry(
            @Value("${plugin.ai.agent.runtime.maximum-resources:16}") int maximumResources,
            @Value("${plugin.ai.agent.runtime.idle-seconds:600}") long idleSeconds) {
        if (maximumResources < 1 || maximumResources > 256 || idleSeconds < 1 || idleSeconds > 86_400) {
            throw new IllegalArgumentException("Native runtime retention settings are invalid");
        }
        this.maximumResources = maximumResources;
        this.idleNanos = Duration.ofSeconds(idleSeconds).toNanos();
    }

    /**
     * Acquire an exclusive lease for a resource identified by directory, key and type.
     * @param directory canonical state directory
     * @param key validated namespace key
     * @param type resource type
     * @param factory resource factory
     * @param <T> resource type
     * @return resource lease
     * @throws IOException invalid path, occupied lease, capacity exhaustion, or closed registry
     */
    public <T extends AutoCloseable> AgentRuntimeStateProvider.Resource<T> acquire(
            Path directory, String key, Class<T> type, AgentRuntimeStateProvider.ResourceFactory<T> factory)
            throws IOException {
        Objects.requireNonNull(directory, "Native state directory");
        AgentRuntimeStateProvider.requireNamespace(key);
        Objects.requireNonNull(type, "Native resource type");
        Objects.requireNonNull(factory, "Native resource factory");
        expireIdle();

        ResourceKey identity = new ResourceKey(directory.toRealPath(), key, type);
        Entry entry;
        synchronized (this) {
            if (closed) {
                throw new IOException("Native runtime retention is closed");
            }
            entry = entries.get(identity);
            if (entry != null) {
                if (entry.borrowed || entry.disposing) {
                    throw new IOException("Native conversation is already in use");
                }
                entry.borrowed = true;
            } else {
                if (entries.size() >= maximumResources) {
                    throw new IOException("Native runtime capacity is full; retry after an idle runtime expires");
                }
                T resource = type.cast(Objects.requireNonNull(factory.create(), "Native resource"));
                entry = new Entry(resource);
                entries.put(identity, entry);
            }
        }

        Entry leased = entry;
        AtomicBoolean released = new AtomicBoolean();
        AtomicBoolean retain = new AtomicBoolean();
        return new AgentRuntimeStateProvider.Resource<>() {
            @Override
            public T value() {
                synchronized (AgentRuntimeResourceRegistry.this) {
                    if (released.get() || closed || entries.get(identity) != leased) {
                        throw new IllegalStateException("Native runtime resource lease is closed");
                    }
                    return type.cast(leased.resource);
                }
            }

            @Override
            public void retain() {
                synchronized (AgentRuntimeResourceRegistry.this) {
                    if (released.get() || closed || entries.get(identity) != leased) {
                        throw new IllegalStateException("Native runtime resource lease is closed");
                    }
                    retain.set(true);
                }
            }

            @Override
            public void close() {
                if (!released.compareAndSet(false, true)) {
                    return;
                }
                boolean dispose = false;
                synchronized (AgentRuntimeResourceRegistry.this) {
                    if (entries.get(identity) == leased) {
                        if (retain.get()) {
                            leased.borrowed = false;
                            leased.idleSince = System.nanoTime();
                        } else {
                            leased.disposing = true;
                            dispose = true;
                        }
                    }
                }
                if (dispose) {
                    dispose(identity, leased);
                }
            }
        };
    }

    /** Close idle entries whose retention interval elapsed. */
    @Scheduled(fixedDelay = 30_000L)
    public void expireIdle() {
        List<Map.Entry<ResourceKey, Entry>> expired = new ArrayList<>();
        long now = System.nanoTime();
        synchronized (this) {
            for (Map.Entry<ResourceKey, Entry> entry : entries.entrySet()) {
                Entry value = entry.getValue();
                if (!value.borrowed && !value.disposing && now - value.idleSince >= idleNanos) {
                    value.disposing = true;
                    expired.add(Map.entry(entry.getKey(), value));
                }
            }
        }
        for (Map.Entry<ResourceKey, Entry> entry : expired) {
            dispose(entry.getKey(), entry.getValue());
        }
    }

    /** Close all retained resources during application shutdown. */
    @Override
    public void destroy() {
        close();
    }

    @Override
    public void close() {
        List<AutoCloseable> resources;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            resources = entries.values().stream().filter(entry -> !entry.disposing)
                    .map(entry -> entry.resource).toList();
            entries.clear();
        }
        closeResources(resources);
    }

    private void dispose(ResourceKey identity, Entry entry) {
        try {
            closeResources(List.of(entry.resource));
        } finally {
            synchronized (this) {
                entries.remove(identity, entry);
            }
        }
    }

    private static void closeResources(List<AutoCloseable> resources) {
        for (AutoCloseable resource : resources) {
            try {
                resource.close();
            } catch (Exception failure) {
                LOGGER.warn("Native runtime cleanup failed; application shutdown may be required");
            }
        }
    }

    private record ResourceKey(Path directory, String key, Class<?> type) { }

    private static final class Entry {
        private final AutoCloseable resource;
        private boolean borrowed = true;
        private boolean disposing;
        private long idleSince;

        private Entry(AutoCloseable resource) {
            this.resource = resource;
        }
    }
}
