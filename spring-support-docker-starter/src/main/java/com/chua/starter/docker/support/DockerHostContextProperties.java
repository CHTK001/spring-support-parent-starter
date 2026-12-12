/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.springframework.boot.context.properties.ConfigurationProperties
 */
package com.chua.starter.docker.support;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix="plugin.docker.host-context")
public class DockerHostContextProperties {
    private String key;
    private long tokenTtlSeconds = 300L;

    public String getKey() {
        return this.key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public long getTokenTtlSeconds() {
        return this.tokenTtlSeconds;
    }

    public void setTokenTtlSeconds(long tokenTtlSeconds) {
        this.tokenTtlSeconds = tokenTtlSeconds;
    }
}

