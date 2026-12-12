/*
 * Decompiled with CFR 0.152.
 */
package com.chua.starter.docker.local;

import java.io.IOException;

public interface DockerTerminal
extends AutoCloseable {
    public void send(String var1) throws IOException;

    public void sendRaw(String var1) throws IOException;

    @Override
    public void close();
}

