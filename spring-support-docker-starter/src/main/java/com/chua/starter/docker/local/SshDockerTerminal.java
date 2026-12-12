/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.ssh.support.client.SshClient$TerminalOperation
 */
package com.chua.starter.docker.local;

import com.chua.ssh.support.client.SshClient;
import com.chua.starter.docker.local.DockerTerminal;
import java.io.IOException;

public class SshDockerTerminal
implements DockerTerminal {
    private final SshClient.TerminalOperation terminal;

    public SshDockerTerminal(SshClient.TerminalOperation terminal) {
        this.terminal = terminal;
    }

    @Override
    public void send(String command) throws IOException {
        this.terminal.send(command);
    }

    @Override
    public void sendRaw(String input) throws IOException {
        this.terminal.sendRaw(input);
    }

    @Override
    public void close() {
        this.terminal.close();
    }
}

