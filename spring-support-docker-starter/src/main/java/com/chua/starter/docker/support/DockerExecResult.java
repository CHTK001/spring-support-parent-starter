/*
 * Decompiled with CFR 0.152.
 */
package com.chua.starter.docker.support;

public record DockerExecResult(int exitCode, String stdout, String stderr) {
    public String out() {
        return this.stdout == null ? "" : this.stdout;
    }

    public String err() {
        return this.stderr == null ? "" : this.stderr;
    }

    public boolean isOk() {
        return this.exitCode == 0;
    }
}

