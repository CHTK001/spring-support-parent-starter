/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 */
package com.chua.starter.docker.local;

import com.chua.starter.docker.local.DockerTerminal;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LocalDockerProcessTerminal
implements DockerTerminal {
    @Generated
    private static final Logger log = LoggerFactory.getLogger(LocalDockerProcessTerminal.class);
    private final Process process;
    private final OutputStream stdin;
    private final Consumer<String> onOutput;
    private final Runnable onClose;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicBoolean closeNotified = new AtomicBoolean(false);

    public LocalDockerProcessTerminal(Process process, Consumer<String> onOutput, Runnable onClose) {
        this.process = process;
        this.stdin = process.getOutputStream();
        this.onOutput = onOutput;
        this.onClose = onClose;
        this.startReader(process.getInputStream());
        this.startReader(process.getErrorStream());
        this.startWatcher();
    }

    private void startReader(InputStream input) {
        Thread thread = new Thread(() -> {
            block9: {
                try (InputStream in = input;){
                    int read;
                    byte[] buffer = new byte[4096];
                    while ((read = in.read(buffer)) >= 0) {
                        if (read <= 0 || this.onOutput == null) continue;
                        this.onOutput.accept(new String(buffer, 0, read, StandardCharsets.UTF_8));
                    }
                }
                catch (IOException e) {
                    if (this.closed.get()) break block9;
                    log.debug("[docker-local] \u7ec8\u7aef\u8f93\u51fa\u8bfb\u53d6\u7ed3\u675f: {}", (Object)e.getMessage());
                }
            }
        });
        thread.setDaemon(true);
        thread.setName("docker-local-terminal-" + thread.getId());
        thread.start();
    }

    private void startWatcher() {
        Thread thread = new Thread(() -> {
            try {
                this.process.waitFor();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            this.notifyClosed();
        });
        thread.setDaemon(true);
        thread.setName("docker-local-terminal-watch-" + thread.getId());
        thread.start();
    }

    private void notifyClosed() {
        if (this.closeNotified.compareAndSet(false, true) && this.onClose != null) {
            try {
                this.onClose.run();
            }
            catch (Exception e) {
                log.debug("[docker-local] \u7ec8\u7aef\u5173\u95ed\u56de\u8c03\u5f02\u5e38: {}", (Object)e.getMessage());
            }
        }
    }

    @Override
    public void send(String command) throws IOException {
        this.sendRaw((String)(command == null ? "" : command + "\n"));
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    @Override
    public void sendRaw(String input) throws IOException {
        if (this.closed.get()) {
            throw new IOException("\u7ec8\u7aef\u5df2\u5173\u95ed");
        }
        OutputStream outputStream = this.stdin;
        synchronized (outputStream) {
            this.stdin.write(this.normalizeLineEndings(input).getBytes(StandardCharsets.UTF_8));
            this.stdin.flush();
        }
    }

    private String normalizeLineEndings(String input) {
        String text;
        String string = text = input == null ? "" : input;
        if (text.indexOf(13) < 0) {
            return text;
        }
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    @Override
    public void close() {
        if (!this.closed.compareAndSet(false, true)) {
            return;
        }
        try {
            this.stdin.close();
        }
        catch (IOException iOException) {
            // empty catch block
        }
        this.process.destroy();
        try {
            if (!this.process.waitFor(2L, TimeUnit.SECONDS)) {
                this.process.destroyForcibly();
            }
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            this.process.destroyForcibly();
        }
        this.notifyClosed();
    }
}

