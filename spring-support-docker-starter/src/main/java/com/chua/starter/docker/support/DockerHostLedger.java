/*
 * Decompiled with CFR 0.152.
 */
package com.chua.starter.docker.support;

public interface DockerHostLedger {
    public boolean existsByAddress(String var1);

    public Long registerHost(String var1, String var2, int var3, String var4, String var5);
}

