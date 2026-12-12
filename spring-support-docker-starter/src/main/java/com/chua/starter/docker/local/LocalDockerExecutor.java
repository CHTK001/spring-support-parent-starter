/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.stereotype.Component
 */
package com.chua.starter.docker.local;

import com.chua.starter.docker.local.DockerTerminal;
import com.chua.starter.docker.local.LocalDockerProcessTerminal;
import com.chua.starter.docker.support.DockerExecResult;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class LocalDockerExecutor {
    @Generated
    private static final Logger log = LoggerFactory.getLogger(LocalDockerExecutor.class);
    public static final int DEFAULT_TIMEOUT_SECONDS = 30;

    public DockerExecResult exec(String command, int timeoutSeconds, Consumer<String> onLine) throws Exception {
        boolean finished;
        Process process;
        ParsedCommand parsed = this.parse(command);
        ProcessBuilder builder = new ProcessBuilder(parsed.args());
        if (parsed.mergeStderr()) {
            builder.redirectErrorStream(true);
        }
        try {
            process = builder.start();
        }
        catch (IOException e) {
            return new DockerExecResult(127, "", "docker: command not found (" + e.getMessage() + ")");
        }
        StringBuilder stdout = new StringBuilder();
        StringBuilder stderr = new StringBuilder();
        Thread outReader = this.readLines(process.getInputStream(), line -> {
            if (onLine != null) {
                onLine.accept((String)line);
            }
            StringBuilder stringBuilder = stdout;
            synchronized (stringBuilder) {
                stdout.append((String)line).append('\n');
            }
        });
        Thread errReader = parsed.mergeStderr() ? null : this.drain(process.getErrorStream(), stderr);
        try {
            finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new IllegalStateException("\u672c\u673a\u547d\u4ee4\u88ab\u4e2d\u65ad: " + parsed.args().get(0), e);
        }
        if (!finished) {
            process.destroyForcibly();
            outReader.join(1000L);
            if (errReader != null) {
                errReader.join(1000L);
            }
            throw new IllegalStateException("\u672c\u673a\u547d\u4ee4\u6267\u884c\u8d85\u65f6(" + timeoutSeconds + "s): " + String.join((CharSequence)" ", parsed.args()));
        }
        outReader.join(TimeUnit.SECONDS.toMillis(5L));
        if (errReader != null) {
            errReader.join(TimeUnit.SECONDS.toMillis(5L));
        }
        return new DockerExecResult(process.exitValue(), stdout.toString(), stderr.toString());
    }

    public FollowHandle follow(String command, Consumer<String> onLine) throws Exception {
        ParsedCommand parsed = this.parse(command);
        ProcessBuilder builder = new ProcessBuilder(parsed.args());
        if (parsed.mergeStderr()) {
            builder.redirectErrorStream(true);
        }
        Process process = builder.start();
        Thread outReader = this.readLines(process.getInputStream(), onLine);
        if (!parsed.mergeStderr()) {
            this.drain(process.getErrorStream(), new StringBuilder());
        }
        return new FollowHandle(process, outReader);
    }

    public DockerTerminal openTerminal(String containerId, String shell, Consumer<String> onOutput, Runnable onClose) throws Exception {
        ArrayList<String> args = new ArrayList<String>();
        args.add("docker");
        args.add("exec");
        args.add("-i");
        args.add(containerId);
        for (String part : (shell == null ? "" : shell).trim().split("\\s+")) {
            if (part.isBlank()) continue;
            args.add(part);
        }
        Process process = new ProcessBuilder(args).start();
        return new LocalDockerProcessTerminal(process, onOutput, onClose);
    }

    public DockerExecResult login(String username, String host, String password, Consumer<String> onLine) throws Exception {
        Process process;
        try {
            process = new ProcessBuilder("docker", "login", "-u", username, "--password-stdin", host).start();
        }
        catch (IOException e) {
            return new DockerExecResult(127, "", "docker: command not found (" + e.getMessage() + ")");
        }
        String safe = password == null ? "" : password.replace("\r", "").replace("\n", "");
        try (OutputStream stdin = process.getOutputStream();){
            stdin.write((safe + "\n").getBytes(StandardCharsets.UTF_8));
            stdin.flush();
        }
        StringBuilder stdout = new StringBuilder();
        StringBuilder stderr = new StringBuilder();
        Thread outReader = this.readLines(process.getInputStream(), line -> {
            StringBuilder stringBuilder = stdout;
            synchronized (stringBuilder) {
                stdout.append((String)line).append('\n');
            }
            if (onLine != null) {
                onLine.accept((String)line);
            }
        });
        Thread errReader = this.drain(process.getErrorStream(), stderr);
        boolean finished = process.waitFor(60L, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly();
            outReader.join(1000L);
            errReader.join(1000L);
            throw new IllegalStateException("\u672c\u673a docker login \u6267\u884c\u8d85\u65f6");
        }
        outReader.join(TimeUnit.SECONDS.toMillis(5L));
        errReader.join(TimeUnit.SECONDS.toMillis(5L));
        return new DockerExecResult(process.exitValue(), stdout.toString(), stderr.toString());
    }

    private Thread readLines(InputStream input, Consumer<String> onLine) {
        Thread thread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8), 8192);){
                String line;
                while ((line = reader.readLine()) != null) {
                    if (onLine == null) continue;
                    onLine.accept(line);
                }
            }
            catch (IOException e) {
                log.debug("[docker-local] \u8bfb\u53d6\u8fdb\u7a0b\u8f93\u51fa\u7ed3\u675f: {}", (Object)e.getMessage());
            }
        });
        thread.setDaemon(true);
        thread.setName("docker-local-exec-" + thread.getId());
        thread.start();
        return thread;
    }

    private Thread drain(InputStream input, StringBuilder target) {
        Thread thread = new Thread(() -> {
            try (InputStream in = input;){
                int read;
                byte[] buffer = new byte[8192];
                while ((read = in.read(buffer)) >= 0) {
                    StringBuilder stringBuilder = target;
                    synchronized (stringBuilder) {
                        target.append(new String(buffer, 0, read, StandardCharsets.UTF_8));
                    }
                }
                return;
            }
            catch (IOException e) {
                log.debug("[docker-local] \u6392\u7a7a\u8fdb\u7a0b\u8f93\u51fa\u7ed3\u675f: {}", (Object)e.getMessage());
            }
        });
        thread.setDaemon(true);
        thread.setName("docker-local-drain-" + thread.getId());
        thread.start();
        return thread;
    }

    private ParsedCommand parse(String command) {
        String raw;
        String string = raw = command == null ? "" : command.trim();
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("\u672c\u673a Docker \u547d\u4ee4\u4e0d\u80fd\u4e3a\u7a7a");
        }
        ArrayList<String> args = new ArrayList<String>();
        boolean mergeStderr = false;
        int i = 0;
        int n = raw.length();
        while (i < n) {
            String value;
            char c = raw.charAt(i);
            if (Character.isWhitespace(c)) {
                ++i;
                continue;
            }
            if (this.isCommandSeparator(raw, i)) break;
            StringBuilder token = new StringBuilder();
            boolean inSingle = false;
            boolean inDouble = false;
            while (i < n) {
                char ch = raw.charAt(i);
                if (inSingle) {
                    if (ch == '\'') {
                        if (i + 3 < n && raw.charAt(i + 1) == '\\' && raw.charAt(i + 2) == '\'' && raw.charAt(i + 3) == '\'') {
                            token.append('\'');
                            i += 4;
                            continue;
                        }
                        inSingle = false;
                        ++i;
                        continue;
                    }
                    token.append(ch);
                    ++i;
                    continue;
                }
                if (inDouble) {
                    char next;
                    if (ch == '\"') {
                        inDouble = false;
                        ++i;
                        continue;
                    }
                    if (ch == '\\' && i + 1 < n && ((next = raw.charAt(i + 1)) == '\"' || next == '\\')) {
                        token.append(next);
                        i += 2;
                        continue;
                    }
                    token.append(ch);
                    ++i;
                    continue;
                }
                if (ch == '\'') {
                    inSingle = true;
                    ++i;
                    continue;
                }
                if (ch == '\"') {
                    inDouble = true;
                    ++i;
                    continue;
                }
                if (Character.isWhitespace(ch) || this.isCommandSeparator(raw, i)) break;
                token.append(ch);
                ++i;
            }
            if ("2>&1".equals(value = token.toString())) {
                mergeStderr = true;
                continue;
            }
            if (value.matches("^\\d*[>&].*") || value.isEmpty()) continue;
            args.add(value);
        }
        if (args.isEmpty()) {
            throw new IllegalArgumentException("\u672c\u673a Docker \u547d\u4ee4\u89e3\u6790\u7ed3\u679c\u4e3a\u7a7a: " + raw);
        }
        return new ParsedCommand(List.copyOf(args), mergeStderr);
    }

    private boolean isCommandSeparator(String raw, int index) {
        char c = raw.charAt(index);
        if (c == ';' || c == '|') {
            return true;
        }
        return c == '&' && index + 1 < raw.length() && raw.charAt(index + 1) == '&';
    }

    private record ParsedCommand(List<String> args, boolean mergeStderr) {
    }

    public static final class FollowHandle
    implements AutoCloseable {
        private final Process process;
        private final Thread reader;

        FollowHandle(Process process, Thread reader) {
            this.process = process;
            this.reader = reader;
        }

        public int await() {
            try {
                this.process.waitFor();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            try {
                this.reader.join(TimeUnit.SECONDS.toMillis(5L));
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return this.process.exitValue();
        }

        @Override
        public void close() {
            if (this.process.isAlive()) {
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
            }
        }
    }
}

