/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.stereotype.Component
 */
package com.chua.starter.docker.context;

import com.chua.starter.docker.support.DockerHostContext;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class DockerHostContextCache {
    @Generated
    private static final Logger log = LoggerFactory.getLogger(DockerHostContextCache.class);
    private static final int MAX_ENTRIES = 256;
    private final Map<Long, DockerHostContext> contexts = new ConcurrentHashMap<Long, DockerHostContext>();

    public void put(DockerHostContext context) {
        if (context == null || context.hostId() == null) {
            return;
        }
        if (this.contexts.size() > 256) {
            this.evictExpired();
        }
        this.contexts.put(context.hostId(), context);
    }

    public DockerHostContext require(Long hostId) {
        DockerHostContext context;
        DockerHostContext dockerHostContext = context = hostId == null ? null : this.contexts.get(hostId);
        if (context == null) {
            throw new IllegalStateException("\u4e3b\u673a\u4e0a\u4e0b\u6587\u4e0d\u5b58\u5728\u6216\u5df2\u5931\u6548\uff0c\u8bf7\u5237\u65b0 Docker \u9875\u9762\u540e\u91cd\u8bd5");
        }
        if (context.expiresAt() <= System.currentTimeMillis()) {
            this.contexts.remove(hostId);
            throw new IllegalStateException("\u4e3b\u673a\u4e0a\u4e0b\u6587\u5df2\u8fc7\u671f\uff0c\u8bf7\u5237\u65b0 Docker \u9875\u9762\u540e\u91cd\u8bd5");
        }
        return context;
    }

    public void evictExpired() {
        long now = System.currentTimeMillis();
        this.contexts.entrySet().removeIf(entry -> entry.getValue() == null || ((DockerHostContext)entry.getValue()).expiresAt() <= now);
    }

    public void evict(Long hostId) {
        if (hostId != null) {
            this.contexts.remove(hostId);
        }
    }
}

