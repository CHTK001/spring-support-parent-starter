/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.chua.common.support.lang.code.ReturnResult
 *  com.chua.ssh.support.client.SshClient$ExecResult
 *  com.chua.ssh.support.client.SshClient$StreamHandle
 *  com.chua.ssh.support.client.SshClient$TerminalOperation
 *  com.chua.ssh.support.client.SshSessions
 *  com.chua.ssh.support.client.SshSessions$Handle
 *  com.chua.starter.common.support.log.MdcWrap
 *  com.fasterxml.jackson.databind.JsonNode
 *  com.fasterxml.jackson.databind.ObjectMapper
 *  com.fasterxml.jackson.databind.node.MissingNode
 *  lombok.Generated
 *  org.slf4j.Logger
 *  org.slf4j.LoggerFactory
 *  org.springframework.http.MediaType
 *  org.springframework.stereotype.Service
 *  org.springframework.web.servlet.mvc.method.annotation.SseEmitter
 */
package com.chua.starter.docker;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.ssh.support.client.SshClient;
import com.chua.ssh.support.client.SshSessions;
import com.chua.starter.common.support.log.MdcWrap;
import com.chua.starter.docker.DockerCreateRequest;
import com.chua.starter.docker.DockerService;
import com.chua.starter.docker.context.DockerHostContextCache;
import com.chua.starter.docker.local.DockerTerminal;
import com.chua.starter.docker.local.LocalDockerExecutor;
import com.chua.starter.docker.local.SshDockerTerminal;
import com.chua.starter.docker.model.DockerNetworkRequest;
import com.chua.starter.docker.model.DockerVolumeRequest;
import com.chua.starter.docker.service.RegistryService;
import com.chua.starter.docker.service.TemplateService;
import com.chua.starter.docker.spi.RegistryConfig;
import com.chua.starter.docker.support.DockerChannel;
import com.chua.starter.docker.support.DockerEngineClient;
import com.chua.starter.docker.support.DockerExecResult;
import com.chua.starter.docker.support.DockerHostContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.invoke.CallSite;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.Generated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class DockerServiceImpl
implements DockerService {
    @Generated
    private static final Logger log = LoggerFactory.getLogger(DockerServiceImpl.class);
    private static final int OUTPUT_TRUNCATE = 65536;
    private static final int EXEC_TIMEOUT_SECONDS = 30;
    private static final int LOCAL_STREAM_TIMEOUT_SECONDS = 300;
    private static final int LOCAL_PULL_TIMEOUT_SECONDS = 1800;
    private static final long SSE_TIMEOUT_MILLIS = 1800000L;
    private static final String IMAGE_PATTERN = "[A-Za-z0-9][A-Za-z0-9._/:@-]*";
    private static final String LOGIN_EOF = "CHUA_DOCKER_LOGIN_EOF";
    private static final DateTimeFormatter API_ISO_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss").withZone(ZoneId.of("UTC"));
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final DockerHostContextCache hostContexts;
    private final LocalDockerExecutor localExecutor;
    private final RegistryService registryService;
    private final TemplateService templateService;
    private final Map<String, ExecSession> execSessions = new ConcurrentHashMap<String, ExecSession>();

    @Override
    public ReturnResult<Map<String, Object>> capability(Long hostId) {
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("installed", false);
        out.put("version", null);
        out.put("compose", false);
        out.put("runtime", "docker");
        try {
            String version;
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                try {
                    String version2 = DockerChannel.client(host).version();
                    out.put("installed", version2 != null && !version2.isBlank());
                    out.put("version", version2);
                }
                catch (Exception e) {
                    log.warn("[docker] API \u901a\u9053\u80fd\u529b\u63a2\u6d4b\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
                }
                return ReturnResult.ok(out);
            }
            this.ensurePosix(hostId);
            DockerExecResult probe = this.execRemote(hostId, "docker version --format '{{.Server.Version}}' 2>/dev/null");
            String string = version = probe.exitCode() == 0 ? probe.stdout().trim() : "";
            if (version.isEmpty()) {
                return ReturnResult.ok(out);
            }
            DockerExecResult compose = this.execRemote(hostId, "docker compose version >/dev/null 2>&1");
            out.put("installed", true);
            out.put("version", version);
            out.put("compose", compose.exitCode() == 0);
            return ReturnResult.ok(out);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.ok(out);
        }
        catch (Exception e) {
            log.warn("[docker] \u80fd\u529b\u63a2\u6d4b\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.ok(out);
        }
    }

    @Override
    public ReturnResult<List<Map<String, Object>>> containers(Long hostId, Boolean all) {
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                return ReturnResult.ok(this.apiContainers(DockerChannel.client(host).listContainersRaw(!Boolean.FALSE.equals(all))));
            }
            this.ensurePosix(hostId);
            String flag = Boolean.FALSE.equals(all) ? "" : " -a";
            DockerExecResult result = this.execRemote(hostId, "docker ps" + flag + " --format '{{json .}}'");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            ArrayList list = new ArrayList();
            for (String line : this.splitLines(result.stdout())) {
                JsonNode node = this.objectMapper.readTree(line);
                LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
                String id = node.path("ID").asText("");
                item.put("id", id);
                item.put("shortId", id.length() > 12 ? id.substring(0, 12) : id);
                item.put("name", this.firstName(node.path("Names").asText("")));
                item.put("image", node.path("Image").asText(""));
                item.put("state", node.path("State").asText(""));
                item.put("status", node.path("Status").asText(""));
                item.put("ports", node.path("Ports").asText(""));
                item.put("network", node.path("Networks").asText(""));
                item.put("runningFor", node.path("RunningFor").asText(""));
                item.put("createdAt", this.toIso(node.path("CreatedAt").asText("")));
                list.add(item);
            }
            return ReturnResult.ok(list);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u5bb9\u5668\u5217\u8868\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.error((String)("\u8bfb\u53d6\u5bb9\u5668\u5217\u8868\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<Map<String, Object>> containerDetail(Long hostId, String id) {
        if (this.isBlank(id)) {
            return ReturnResult.error((String)"\u5bb9\u5668\u6807\u8bc6\u4e0d\u80fd\u4e3a\u7a7a");
        }
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                return ReturnResult.ok(this.parseInspect(DockerChannel.client(host).inspectContainerRaw(id)));
            }
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker inspect " + this.shellSafe(id) + " 2>&1");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            JsonNode root = this.objectMapper.readTree(result.stdout());
            JsonNode node = root.isArray() && root.size() > 0 ? root.get(0) : root;
            return ReturnResult.ok(this.parseInspect(node));
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u5bb9\u5668\u8be6\u60c5\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, id, e.getMessage()});
            return ReturnResult.error((String)("\u8bfb\u53d6\u5bb9\u5668\u8be6\u60c5\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<Boolean> containerAction(Long hostId, String id, String action) {
        try {
            if (!List.of("start", "stop", "restart", "pause", "unpause", "kill").contains(action)) {
                return ReturnResult.error((String)("\u4e0d\u652f\u6301\u7684\u64cd\u4f5c: " + action));
            }
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                DockerChannel.client(host).containerAction(id, action);
                return ReturnResult.ok((Object)true);
            }
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker " + action + " " + this.shellSafe(id) + " 2>&1");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            return ReturnResult.ok((Object)true);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u5bb9\u5668\u64cd\u4f5c\u5931\u8d25 hostId={} {} {}: {}", new Object[]{hostId, id, action, e.getMessage()});
            return ReturnResult.error((String)("\u64cd\u4f5c\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<Boolean> removeContainer(Long hostId, String id, Boolean force) {
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                DockerChannel.client(host).removeContainer(id, Boolean.TRUE.equals(force));
                return ReturnResult.ok((Object)true);
            }
            this.ensurePosix(hostId);
            String flag = Boolean.TRUE.equals(force) ? " -f" : "";
            DockerExecResult result = this.execRemote(hostId, "docker rm" + flag + " " + this.shellSafe(id) + " 2>&1");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            return ReturnResult.ok((Object)true);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u5220\u9664\u5bb9\u5668\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, id, e.getMessage()});
            return ReturnResult.error((String)("\u5220\u9664\u5bb9\u5668\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public SseEmitter removeContainerStream(Long hostId, String id, Boolean force) {
        SseEmitter emitter = new SseEmitter(Long.valueOf(1800000L));
        CompletableFuture.runAsync(MdcWrap.wrap(() -> {
            if (this.isBlank(id)) {
                this.sendEvent(emitter, "error", "\u5bb9\u5668\u6807\u8bc6\u4e0d\u80fd\u4e3a\u7a7a");
                emitter.complete();
                return;
            }
            try {
                DockerHostContext host = this.requireHost(hostId);
                if (DockerChannel.isApiMode(host)) {
                    this.sendEvent(emitter, "step", "\u5378\u8f7d\u5bb9\u5668 " + id);
                    DockerChannel.client(host).removeContainer(id, Boolean.TRUE.equals(force));
                    this.sendEvent(emitter, "done", id);
                    emitter.complete();
                    return;
                }
            }
            catch (Exception e) {
                log.warn("[docker] \u5220\u9664\u5bb9\u5668\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, id, e.getMessage()});
                this.sendEvent(emitter, "error", "\u5220\u9664\u5bb9\u5668\u5931\u8d25: " + e.getMessage());
                emitter.complete();
                return;
            }
            String flag = Boolean.TRUE.equals(force) ? " -f" : "";
            this.execStream(hostId, emitter, "\u5378\u8f7d\u5bb9\u5668 " + id, "docker rm" + flag + " " + this.shellSafe(id) + " 2>&1", id);
        }));
        return emitter;
    }

    @Override
    public SseEmitter runContainer(Long hostId, DockerCreateRequest request) {
        SseEmitter emitter = new SseEmitter(Long.valueOf(1800000L));
        CompletableFuture.runAsync(MdcWrap.wrap(() -> {
            SshSessions.Handle[] handleRef = new SshSessions.Handle[1];
            try {
                SshSessions.Handle handle;
                this.ensurePosix(hostId);
                if (request == null) {
                    this.sendEvent(emitter, "error", "\u521b\u5efa\u53c2\u6570\u4e0d\u80fd\u4e3a\u7a7a");
                    emitter.complete();
                    return;
                }
                this.templateService.fill(request);
                if (this.isBlank(request.getImage())) {
                    this.sendEvent(emitter, "error", "\u955c\u50cf\u4e0d\u80fd\u4e3a\u7a7a");
                    emitter.complete();
                    return;
                }
                String image = request.getImage().trim();
                if (!image.matches(IMAGE_PATTERN)) {
                    this.sendEvent(emitter, "error", "\u955c\u50cf\u540d\u4e0d\u5408\u6cd5: " + image);
                    emitter.complete();
                    return;
                }
                String pullRef = this.registryService.pullRef(request.getRegistryId(), image);
                String run = this.buildRunCommand(request, pullRef);
                DockerHostContext host = this.requireHost(hostId);
                if (DockerChannel.isApiMode(host)) {
                    this.runContainerViaApi(DockerChannel.client(host), emitter, request, pullRef);
                    return;
                }
                if (this.isLocalHost(host)) {
                    this.runContainerLocal(hostId, emitter, request, pullRef, run);
                    return;
                }
                handleRef[0] = handle = this.openSsh(host);
                if (!Boolean.FALSE.equals(request.getPull())) {
                    if (!this.loginRegistry(handle, emitter, request.getRegistryId())) {
                        emitter.complete();
                        return;
                    }
                    this.sendEvent(emitter, "step", "\u62c9\u53d6\u955c\u50cf " + pullRef);
                    int pullCode = handle.client().exec().command("docker pull " + this.shQuote(pullRef) + " 2>&1").stream(line -> this.sendEvent(emitter, "log", (String)line)).exitCode();
                    if (pullCode != 0) {
                        this.sendEvent(emitter, "error", "\u62c9\u53d6\u955c\u50cf\u5931\u8d25\uff08\u9000\u51fa\u7801 " + pullCode + "\uff09\uff0c\u8bf7\u786e\u8ba4\u955c\u50cf\u540d\u4e0e\u7f51\u7edc");
                        emitter.complete();
                        return;
                    }
                }
                this.sendEvent(emitter, "step", "\u521b\u5efa\u5e76\u542f\u52a8\u5bb9\u5668");
                String[] lastLine = new String[1];
                int runCode = handle.client().exec().command(run + " 2>&1").stream(line -> {
                    lastLine[0] = line;
                    this.sendEvent(emitter, "log", (String)line);
                }).exitCode();
                if (runCode != 0) {
                    this.sendEvent(emitter, "error", "\u521b\u5efa\u5bb9\u5668\u5931\u8d25\uff08\u9000\u51fa\u7801 " + runCode + "\uff09: " + this.safe(lastLine[0]));
                    emitter.complete();
                    return;
                }
                this.sendEvent(emitter, "done", this.safe(lastLine[0]).trim());
                emitter.complete();
            }
            catch (IllegalArgumentException | IllegalStateException e) {
                this.sendEvent(emitter, "error", e.getMessage());
                emitter.complete();
            }
            catch (UnsupportedOperationException e) {
                this.sendEvent(emitter, "error", e.getMessage());
                emitter.complete();
            }
            catch (Exception e) {
                log.warn("[docker] \u521b\u5efa\u5bb9\u5668\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
                this.sendEvent(emitter, "error", "\u521b\u5efa\u5bb9\u5668\u5931\u8d25: " + e.getMessage());
                emitter.complete();
            }
            finally {
                if (handleRef[0] != null) {
                    handleRef[0].close();
                }
            }
        }));
        return emitter;
    }

    @Override
    public ReturnResult<String> containerLogs(Long hostId, String id, Integer tail) {
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                int lines = tail == null || tail < 1 ? 200 : tail;
                return ReturnResult.ok((Object)this.truncate(DockerChannel.client(host).containerLogs(id, lines)));
            }
            this.ensurePosix(hostId);
            int lines = tail == null || tail < 1 ? 200 : tail;
            DockerExecResult result = this.execRemote(hostId, "docker logs --tail " + lines + " " + this.shellSafe(id) + " 2>&1");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            return ReturnResult.ok((Object)this.truncate(result.stdout()));
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u5bb9\u5668\u65e5\u5fd7\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, id, e.getMessage()});
            return ReturnResult.error((String)("\u8bfb\u53d6\u65e5\u5fd7\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public SseEmitter streamContainerLogs(Long hostId, String id, Integer tail) {
        SseEmitter emitter = new SseEmitter(Long.valueOf(1800000L));
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        CompletableFuture.runAsync(MdcWrap.wrap(() -> {
            block4: {
                SshSessions.Handle[] handleRef = new SshSessions.Handle[1];
                try {
                    SshClient.StreamHandle[] streamHandleRef;
                    SshSessions.Handle handle;
                    DockerHostContext host = this.requireHost(hostId);
                    if (DockerChannel.isApiMode(host)) {
                        DockerChannel.streamLogsViaApi(DockerChannel.client(host), emitter, sessionId, id, tail, msg -> log.warn("[docker] \u65e5\u5fd7\u6d41\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, id, msg}));
                        return;
                    }
                    if (this.isLocalHost(host)) {
                        this.streamContainerLogsLocal(hostId, emitter, sessionId, id, tail);
                        return;
                    }
                    this.ensurePosix(hostId);
                    handleRef[0] = handle = this.openSsh(host);
                    int lines = tail == null || tail < 1 ? 100 : tail;
                    String cmd = "docker logs -f --tail " + lines + " " + this.shellSafe(id) + " 2>&1";
                    SshClient.StreamHandle streamHandle = handle.client().exec().command(cmd).follow(line -> {
                        if (!this.sendEvent(emitter, "log", (String)line)) {
                            try {
                                streamHandleRef[0].close();
                            }
                            catch (Exception exception) {
                                // empty catch block
                            }
                        }
                    });
                    streamHandleRef = new SshClient.StreamHandle[]{streamHandle};
                    Runnable cleanup = () -> {
                        try {
                            streamHandle.close();
                        }
                        catch (Exception exception) {
                            // empty catch block
                        }
                        if (handleRef[0] != null) {
                            handleRef[0].close();
                        }
                    };
                    emitter.onCompletion(cleanup);
                    emitter.onTimeout(cleanup);
                    emitter.onError(e -> cleanup.run());
                    this.sendEvent(emitter, "session", sessionId);
                }
                catch (Exception e2) {
                    log.warn("[docker] \u65e5\u5fd7\u6d41\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, id, e2.getMessage()});
                    this.sendEvent(emitter, "error", "\u65e5\u5fd7\u6d41\u542f\u52a8\u5931\u8d25: " + e2.getMessage());
                    emitter.complete();
                    if (handleRef[0] == null) break block4;
                    handleRef[0].close();
                }
            }
        }));
        return emitter;
    }

    @Override
    public SseEmitter execContainer(Long hostId, String id, String command) {
        SseEmitter emitter = new SseEmitter(Long.valueOf(1800000L));
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        CompletableFuture.runAsync(MdcWrap.wrap(() -> {
            block4: {
                SshSessions.Handle[] handleRef = new SshSessions.Handle[1];
                SshClient.TerminalOperation[] terminalRef = new SshClient.TerminalOperation[1];
                try {
                    SshClient.TerminalOperation terminal;
                    SshSessions.Handle handle;
                    DockerHostContext host = this.requireHost(hostId);
                    if (DockerChannel.isApiMode(host)) {
                        this.sendEvent(emitter, "error", "\u5f53\u524d\u4e3b\u673a Docker \u4e3a API \u901a\u9053\uff0c\u6682\u4e0d\u652f\u6301\u8fdb\u5165\u5bb9\u5668\uff1b\u8bf7\u5c06\u8be5\u4e3b\u673a Docker \u901a\u9053\u5207\u6362\u4e3a CMD \u540e\u91cd\u8bd5");
                        emitter.complete();
                        return;
                    }
                    if (this.isLocalHost(host)) {
                        DockerTerminal[] localTerminalRef;
                        String shell = this.isBlank(command) ? "/bin/sh" : command.trim();
                        DockerTerminal localTerminal = this.localExecutor.openTerminal(this.shellSafe(id), shell, data -> {
                            if (!this.sendEvent(emitter, "output", (String)data) && localTerminalRef[0] != null) {
                                localTerminalRef[0].close();
                            }
                        }, () -> {
                            this.sendEvent(emitter, "closed", "Session closed");
                            emitter.complete();
                            this.execSessions.remove(sessionId);
                        });
                        localTerminalRef = new DockerTerminal[]{localTerminal};
                        this.execSessions.put(sessionId, new ExecSession(sessionId, localTerminal, null, hostId));
                        Runnable localCleanup = () -> this.closeExecSession(sessionId);
                        emitter.onCompletion(localCleanup);
                        emitter.onTimeout(localCleanup);
                        emitter.onError(e -> localCleanup.run());
                        this.sendEvent(emitter, "session", sessionId);
                        return;
                    }
                    this.ensurePosix(hostId);
                    handleRef[0] = handle = this.openSsh(host);
                    String shell = this.isBlank(command) ? "/bin/sh" : command.trim();
                    String execCmd = "docker exec -it " + this.shellSafe(id) + " " + shell;
                    terminalRef[0] = terminal = handle.client().terminal().width(120).height(30).onOutput(data -> {
                        SshClient.TerminalOperation t;
                        if (!this.sendEvent(emitter, "output", (String)data) && (t = terminalRef[0]) != null) {
                            t.close();
                        }
                    }).onClose(() -> {
                        this.sendEvent(emitter, "closed", "Session closed");
                        emitter.complete();
                        if (handleRef[0] != null) {
                            handleRef[0].close();
                        }
                        this.execSessions.remove(sessionId);
                    }).connect();
                    SshDockerTerminal dockerTerminal = new SshDockerTerminal(terminal);
                    dockerTerminal.send(execCmd);
                    this.execSessions.put(sessionId, new ExecSession(sessionId, dockerTerminal, handle, hostId));
                    Runnable cleanup = () -> this.closeExecSession(sessionId);
                    emitter.onCompletion(cleanup);
                    emitter.onTimeout(cleanup);
                    emitter.onError(e -> cleanup.run());
                    this.sendEvent(emitter, "session", sessionId);
                }
                catch (Exception e2) {
                    log.warn("[docker] \u8fdb\u5165\u5bb9\u5668\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, id, e2.getMessage()});
                    this.sendEvent(emitter, "error", "\u8fdb\u5165\u5bb9\u5668\u5931\u8d25: " + e2.getMessage());
                    emitter.complete();
                    if (handleRef[0] == null) break block4;
                    handleRef[0].close();
                }
            }
        }));
        return emitter;
    }

    @Override
    public ReturnResult<Void> execInput(Long hostId, String id, String sessionId, String input) {
        ExecSession session = this.execSessions.get(sessionId);
        if (session == null) {
            return ReturnResult.error((String)("\u4f1a\u8bdd\u4e0d\u5b58\u5728\u6216\u5df2\u5173\u95ed: " + sessionId));
        }
        try {
            session.terminal.sendRaw(input);
            return ReturnResult.success();
        }
        catch (Exception e) {
            return ReturnResult.error((String)("\u53d1\u9001\u8f93\u5165\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<Void> execClose(Long hostId, String id, String sessionId) {
        if (this.execSessions.get(sessionId) == null) {
            return ReturnResult.error((String)("\u4f1a\u8bdd\u4e0d\u5b58\u5728\u6216\u5df2\u5173\u95ed: " + sessionId));
        }
        this.closeExecSession(sessionId);
        return ReturnResult.success();
    }

    private void closeExecSession(String sessionId) {
        ExecSession session = this.execSessions.remove(sessionId);
        if (session != null) {
            try {
                session.terminal.close();
            }
            catch (Exception e) {
                log.debug("[docker] \u5173\u95ed\u7ec8\u7aef\u5f02\u5e38: {}", (Object)e.getMessage());
            }
            if (session.handle != null) {
                session.handle.close();
            }
        }
    }

    @Override
    public ReturnResult<List<Map<String, Object>>> images(Long hostId) {
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                return ReturnResult.ok(this.apiImages(DockerChannel.client(host).listImagesRaw()));
            }
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker images --format '{{json .}}'");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            ArrayList list = new ArrayList();
            for (String line : this.splitLines(result.stdout())) {
                JsonNode node = this.objectMapper.readTree(line);
                LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
                String id = node.path("ID").asText("");
                item.put("id", id);
                item.put("shortId", id.length() > 19 ? id.substring(7, 19) : id);
                item.put("repository", node.path("Repository").asText(""));
                item.put("tag", node.path("Tag").asText(""));
                item.put("size", node.path("Size").asText(""));
                item.put("createdAt", this.toIso(node.path("CreatedAt").asText("")));
                list.add(item);
            }
            return ReturnResult.ok(list);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u955c\u50cf\u5217\u8868\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.error((String)("\u8bfb\u53d6\u955c\u50cf\u5217\u8868\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public SseEmitter pullImage(Long hostId, String image, String registryId) {
        SseEmitter emitter = new SseEmitter(Long.valueOf(1800000L));
        CompletableFuture.runAsync(MdcWrap.wrap(() -> {
            SshSessions.Handle[] handleRef = new SshSessions.Handle[1];
            try {
                SshSessions.Handle handle;
                if (this.isBlank(image) || !image.trim().matches(IMAGE_PATTERN)) {
                    this.sendEvent(emitter, "error", "\u955c\u50cf\u540d\u4e0d\u5408\u6cd5: " + image);
                    emitter.complete();
                    return;
                }
                String pullRef = this.registryService.pullRef(registryId, image.trim());
                DockerHostContext host = this.requireHost(hostId);
                if (DockerChannel.isApiMode(host)) {
                    try {
                        if (this.pullImageViaApi(DockerChannel.client(host), emitter, pullRef, registryId)) {
                            this.sendEvent(emitter, "done", pullRef);
                        }
                    }
                    catch (Exception e) {
                        log.warn("[docker] \u62c9\u53d6\u955c\u50cf\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, image, e.getMessage()});
                        this.sendEvent(emitter, "error", "\u62c9\u53d6\u5931\u8d25: " + e.getMessage());
                    }
                    emitter.complete();
                    return;
                }
                this.ensurePosix(hostId);
                handleRef[0] = handle = this.openSsh(host);
                if (!this.loginRegistry(handle, emitter, registryId)) {
                    emitter.complete();
                    return;
                }
                this.sendEvent(emitter, "step", "\u62c9\u53d6 " + pullRef);
                int code = handle.client().exec().command("docker pull " + this.shQuote(pullRef) + " 2>&1").stream(line -> this.sendEvent(emitter, "log", (String)line)).exitCode();
                if (code == 0) {
                    this.sendEvent(emitter, "done", pullRef);
                } else {
                    this.sendEvent(emitter, "error", "\u62c9\u53d6\u5931\u8d25\uff08\u9000\u51fa\u7801 " + code + "\uff09");
                }
                emitter.complete();
            }
            catch (IllegalArgumentException | IllegalStateException e) {
                this.sendEvent(emitter, "error", e.getMessage());
                emitter.complete();
            }
            catch (UnsupportedOperationException e) {
                this.sendEvent(emitter, "error", e.getMessage());
                emitter.complete();
            }
            catch (Exception e) {
                log.warn("[docker] \u62c9\u53d6\u955c\u50cf\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, image, e.getMessage()});
                this.sendEvent(emitter, "error", "\u62c9\u53d6\u955c\u50cf\u5931\u8d25: " + e.getMessage());
                emitter.complete();
            }
            finally {
                if (handleRef[0] != null) {
                    handleRef[0].close();
                }
            }
        }));
        return emitter;
    }

    @Override
    public ReturnResult<Boolean> removeImage(Long hostId, String imageId, Boolean force) {
        try {
            if (this.isBlank(imageId)) {
                return ReturnResult.error((String)"\u955c\u50cf\u6807\u8bc6\u4e0d\u80fd\u4e3a\u7a7a");
            }
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                DockerChannel.client(host).removeImage(imageId.trim(), Boolean.TRUE.equals(force));
                return ReturnResult.ok((Object)true);
            }
            this.ensurePosix(hostId);
            String flag = Boolean.TRUE.equals(force) ? " -f" : "";
            DockerExecResult result = this.execRemote(hostId, "docker rmi" + flag + " " + this.shQuote(imageId.trim()) + " 2>&1");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            return ReturnResult.ok((Object)true);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u5220\u9664\u955c\u50cf\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, imageId, e.getMessage()});
            return ReturnResult.error((String)("\u5220\u9664\u955c\u50cf\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public SseEmitter removeImageStream(Long hostId, String imageId, Boolean force) {
        SseEmitter emitter = new SseEmitter(Long.valueOf(1800000L));
        CompletableFuture.runAsync(MdcWrap.wrap(() -> {
            if (this.isBlank(imageId)) {
                this.sendEvent(emitter, "error", "\u955c\u50cf\u6807\u8bc6\u4e0d\u80fd\u4e3a\u7a7a");
                emitter.complete();
                return;
            }
            try {
                DockerHostContext host = this.requireHost(hostId);
                if (DockerChannel.isApiMode(host)) {
                    this.sendEvent(emitter, "step", "\u5378\u8f7d\u955c\u50cf " + imageId);
                    DockerChannel.client(host).removeImage(imageId.trim(), Boolean.TRUE.equals(force));
                    this.sendEvent(emitter, "done", imageId);
                    emitter.complete();
                    return;
                }
            }
            catch (Exception e) {
                log.warn("[docker] \u5220\u9664\u955c\u50cf\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, imageId, e.getMessage()});
                this.sendEvent(emitter, "error", "\u5220\u9664\u955c\u50cf\u5931\u8d25: " + e.getMessage());
                emitter.complete();
                return;
            }
            String flag = Boolean.TRUE.equals(force) ? " -f" : "";
            this.execStream(hostId, emitter, "\u5378\u8f7d\u955c\u50cf " + imageId, "docker rmi" + flag + " " + this.shQuote(imageId.trim()) + " 2>&1", imageId);
        }));
        return emitter;
    }

    @Override
    public ReturnResult<List<Map<String, Object>>> networks(Long hostId) {
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                return ReturnResult.ok(this.apiNetworks(DockerChannel.client(host).listNetworksRaw()));
            }
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker network ls --format '{{json .}}'");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            ArrayList list = new ArrayList();
            for (String line : this.splitLines(result.stdout())) {
                JsonNode node = this.objectMapper.readTree(line);
                LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
                item.put("id", node.path("ID").asText(""));
                item.put("name", node.path("Name").asText(""));
                item.put("driver", node.path("Driver").asText(""));
                item.put("scope", node.path("Scope").asText(""));
                list.add(item);
            }
            return ReturnResult.ok(list);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u7f51\u7edc\u5217\u8868\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.error((String)("\u8bfb\u53d6\u7f51\u7edc\u5217\u8868\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<List<Map<String, Object>>> volumes(Long hostId) {
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                return ReturnResult.ok(this.apiVolumes(DockerChannel.client(host).listVolumesRaw()));
            }
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker volume ls --format '{{json .}}'");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            ArrayList list = new ArrayList();
            for (String line : this.splitLines(result.stdout())) {
                JsonNode node = this.objectMapper.readTree(line);
                LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
                item.put("name", node.path("Name").asText(""));
                item.put("driver", node.path("Driver").asText(""));
                item.put("mountpoint", node.path("Mountpoint").asText(""));
                list.add(item);
            }
            return ReturnResult.ok(list);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u5377\u5217\u8868\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.error((String)("\u8bfb\u53d6\u5377\u5217\u8868\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<Map<String, Object>> prune(Long hostId) {
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                return ReturnResult.ok(DockerChannel.client(host).prune());
            }
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker system prune -af --volumes 2>&1");
            if (result.exitCode() != 0) {
                return this.dockerFail(result);
            }
            LinkedHashMap<String, String> out = new LinkedHashMap<String, String>();
            out.put("output", this.truncate(result.stdout()));
            return ReturnResult.ok(out);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u6e05\u7406\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.error((String)("\u6e05\u7406\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<Map<String, Object>> createNetwork(Long hostId, DockerNetworkRequest request) {
        try {
            DockerExecResult result;
            String driver;
            String name;
            String string = name = request == null || this.isBlank(request.getName()) ? "" : request.getName().trim();
            if (this.isBlank(name)) {
                return ReturnResult.error((String)"\u8bf7\u586b\u5199\u7f51\u7edc\u540d\u79f0");
            }
            if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
                return ReturnResult.error((String)("\u7f51\u7edc\u540d\u53ea\u5141\u8bb8\u5b57\u6bcd\u3001\u6570\u5b57\u3001\u4e0b\u5212\u7ebf\u3001\u70b9\u4e0e\u8fde\u5b57\u7b26: " + name));
            }
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                String driver2 = request.getDriver() == null ? "" : request.getDriver().trim();
                LinkedHashMap<String, Object> spec = new LinkedHashMap<String, Object>();
                spec.put("Name", name);
                spec.put("Driver", driver2.isEmpty() ? "bridge" : driver2);
                Map<String, Object> options = this.optionMap(request.getOptions());
                if (!options.isEmpty()) {
                    spec.put("Options", options);
                }
                DockerChannel.client(host).createNetwork(spec);
                return this.apiNetworkInspect(DockerChannel.client(host), name);
            }
            this.ensurePosix(hostId);
            StringBuilder cmd = new StringBuilder("docker network create --driver bridge ").append(this.shQuote(name));
            String string2 = driver = request.getDriver() == null ? "" : request.getDriver().trim();
            if (!driver.isEmpty()) {
                cmd.append(" --driver ").append(driver);
            }
            if (request.getOptions() != null) {
                for (String option : request.getOptions()) {
                    cmd.append(" --opt ").append(this.shQuote(option));
                }
            }
            if ((result = this.execRemote(hostId, cmd.toString())).exitCode() != 0) {
                return this.dockerFail(result);
            }
            return this.parseNetworkInspect(hostId, name);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u521b\u5efa\u7f51\u7edc\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.error((String)("\u521b\u5efa\u7f51\u7edc\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<Boolean> removeNetwork(Long hostId, String id) {
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                DockerChannel.client(host).removeNetwork(id);
                return ReturnResult.ok((Object)true);
            }
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker network rm " + this.shellSafe(id));
            return result.exitCode() == 0 ? ReturnResult.ok((Object)true) : this.dockerFail(result);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u5220\u9664\u7f51\u7edc\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.error((String)("\u5220\u9664\u7f51\u7edc\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<Map<String, Object>> createVolume(Long hostId, DockerVolumeRequest request) {
        try {
            DockerExecResult result;
            String driver;
            String name;
            String string = name = request == null || this.isBlank(request.getName()) ? "" : request.getName().trim();
            if (this.isBlank(name)) {
                return ReturnResult.error((String)"\u8bf7\u586b\u5199\u5377\u540d\u79f0");
            }
            if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
                return ReturnResult.error((String)("\u5377\u540d\u53ea\u5141\u8bb8\u5b57\u6bcd\u3001\u6570\u5b57\u3001\u4e0b\u5212\u7ebf\u3001\u70b9\u4e0e\u8fde\u5b57\u7b26: " + name));
            }
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                String driver2 = request.getDriver() == null ? "" : request.getDriver().trim();
                LinkedHashMap<String, Object> spec = new LinkedHashMap<String, Object>();
                spec.put("Name", name);
                spec.put("Driver", driver2.isEmpty() ? "local" : driver2);
                LinkedHashMap<String, Object> options = new LinkedHashMap<String, Object>();
                LinkedHashMap<String, Object> labels = new LinkedHashMap<String, Object>();
                this.splitVolumeOptions(request.getOptions(), options, labels);
                if (!options.isEmpty()) {
                    spec.put("Options", options);
                }
                if (!labels.isEmpty()) {
                    spec.put("Labels", labels);
                }
                DockerChannel.client(host).createVolume(spec);
                return this.apiVolumeInspect(DockerChannel.client(host), name);
            }
            this.ensurePosix(hostId);
            StringBuilder cmd = new StringBuilder("docker volume create --driver local --name ").append(this.shQuote(name));
            String string2 = driver = request.getDriver() == null ? "" : request.getDriver().trim();
            if (!driver.isEmpty()) {
                cmd.append(" --driver ").append(driver);
            }
            if (request.getOptions() != null) {
                for (String option : request.getOptions()) {
                    if (this.isVolumeLabelOption(option)) {
                        cmd.append(" --label ").append(this.shQuote(option));
                        continue;
                    }
                    cmd.append(" --opt ").append(this.shQuote(option));
                }
            }
            if ((result = this.execRemote(hostId, cmd.toString())).exitCode() != 0) {
                return this.dockerFail(result);
            }
            return this.parseVolumeInspect(hostId, name);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u521b\u5efa\u5377\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.error((String)("\u521b\u5efa\u5377\u5931\u8d25: " + e.getMessage()));
        }
    }

    @Override
    public ReturnResult<Boolean> removeVolume(Long hostId, String name) {
        try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
                DockerChannel.client(host).removeVolume(name);
                return ReturnResult.ok((Object)true);
            }
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker volume rm " + this.shellSafe(name));
            return result.exitCode() == 0 ? ReturnResult.ok((Object)true) : this.dockerFail(result);
        }
        catch (UnsupportedOperationException e) {
            return ReturnResult.error((String)e.getMessage());
        }
        catch (Exception e) {
            log.warn("[docker] \u5220\u9664\u5377\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            return ReturnResult.error((String)("\u5220\u9664\u5377\u5931\u8d25: " + e.getMessage()));
        }
    }

    private List<Map<String, Object>> apiContainers(JsonNode root) {
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        if (root == null || !root.isArray()) {
            return list;
        }
        for (JsonNode node : root) {
            LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
            String id = node.path("Id").asText("");
            item.put("id", id);
            item.put("shortId", id.length() > 12 ? id.substring(0, 12) : id);
            JsonNode names = node.path("Names");
            String name = names.isArray() && names.size() > 0 ? names.get(0).asText("") : "";
            item.put("name", this.stripSlash(name));
            item.put("image", node.path("Image").asText(""));
            item.put("state", node.path("State").asText(""));
            item.put("status", node.path("Status").asText(""));
            item.put("ports", this.apiPortSummary(node.path("Ports")));
            item.put("network", String.join((CharSequence)",", this.fieldNames(node.path("NetworkSettings").path("Networks"))));
            long created = node.path("Created").asLong(0L);
            item.put("runningFor", this.relativeTime(created));
            item.put("createdAt", this.epochToIso(created));
            list.add(item);
        }
        return list;
    }

    private List<Map<String, Object>> apiImages(JsonNode root) {
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        if (root == null || !root.isArray()) {
            return list;
        }
        for (JsonNode node : root) {
            LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
            String id = node.path("Id").asText("");
            item.put("id", id);
            item.put("shortId", id.length() > 19 ? id.substring(7, 19) : id);
            String repository = "";
            String tag = "";
            JsonNode repoTags = node.path("RepoTags");
            if (repoTags.isArray() && repoTags.size() > 0) {
                String repoTag = repoTags.get(0).asText("");
                int idx = repoTag.lastIndexOf(58);
                if (idx > 0) {
                    repository = repoTag.substring(0, idx);
                    tag = repoTag.substring(idx + 1);
                } else {
                    repository = repoTag;
                }
            }
            item.put("repository", repository);
            item.put("tag", tag);
            item.put("size", this.humanSize(node.path("Size").asLong(0L)));
            item.put("createdAt", this.epochToIso(node.path("Created").asLong(0L)));
            list.add(item);
        }
        return list;
    }

    private List<Map<String, Object>> apiNetworks(JsonNode root) {
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        if (root == null || !root.isArray()) {
            return list;
        }
        for (JsonNode node : root) {
            LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
            item.put("id", node.path("Id").asText(""));
            item.put("name", node.path("Name").asText(""));
            item.put("driver", node.path("Driver").asText(""));
            item.put("scope", node.path("Scope").asText(""));
            list.add(item);
        }
        return list;
    }

    private List<Map<String, Object>> apiVolumes(JsonNode root) {
        ArrayList<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        if (root == null || !root.isObject()) {
            return list;
        }
        for (JsonNode node : root.path("Volumes")) {
            LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
            item.put("name", node.path("Name").asText(""));
            item.put("driver", node.path("Driver").asText(""));
            item.put("mountpoint", node.path("Mountpoint").asText(""));
            list.add(item);
        }
        return list;
    }

    private ReturnResult<Map<String, Object>> apiNetworkInspect(DockerEngineClient client, String name) throws IOException, InterruptedException {
        JsonNode node = client.inspectNetworkRaw(name);
        if (node == null || !node.isObject()) {
            return ReturnResult.error((String)"\u7f51\u7edc\u521b\u5efa\u7ed3\u679c\u65e0\u6cd5\u89e3\u6790");
        }
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", node.path("Id").asText(""));
        out.put("name", node.path("Name").asText(""));
        out.put("driver", node.path("Driver").asText(""));
        out.put("scope", node.path("Scope").asText(""));
        out.put("labels", this.toLabelMap(node.path("Labels")));
        return ReturnResult.ok(out);
    }

    private ReturnResult<Map<String, Object>> apiVolumeInspect(DockerEngineClient client, String name) throws IOException, InterruptedException {
        JsonNode node = client.inspectVolumeRaw(name);
        if (node == null || !node.isObject()) {
            return ReturnResult.error((String)"\u5377\u521b\u5efa\u7ed3\u679c\u65e0\u6cd5\u89e3\u6790");
        }
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("name", node.path("Name").asText(""));
        out.put("driver", node.path("Driver").asText(""));
        out.put("mountpoint", node.path("Mountpoint").asText(""));
        out.put("labels", this.toLabelMap(node.path("Labels")));
        return ReturnResult.ok(out);
    }

    private void runContainerViaApi(DockerEngineClient client, SseEmitter emitter, DockerCreateRequest request, String pullRef) {
        try {
            if (!Boolean.FALSE.equals(request.getPull())) {
                this.sendEvent(emitter, "step", "\u62c9\u53d6\u955c\u50cf " + pullRef);
                if (!this.pullImageViaApi(client, emitter, pullRef, request.getRegistryId())) {
                    emitter.complete();
                    return;
                }
            }
            this.sendEvent(emitter, "step", "\u521b\u5efa\u5e76\u542f\u52a8\u5bb9\u5668");
            String containerId = client.createContainer(this.safe(request.getName()).trim(), this.buildRunSpec(request, pullRef));
            client.startContainer(containerId);
            this.sendEvent(emitter, "done", containerId);
        }
        catch (Exception e) {
            log.warn("[docker] \u521b\u5efa\u5bb9\u5668\u5931\u8d25(API): {}", (Object)e.getMessage());
            this.sendEvent(emitter, "error", "\u521b\u5efa\u5bb9\u5668\u5931\u8d25: " + e.getMessage());
        }
        emitter.complete();
    }

    private boolean pullImageViaApi(DockerEngineClient client, SseEmitter emitter, String pullRef, String registryId) throws IOException, InterruptedException {
        String fromImage = pullRef;
        String tag = null;
        if (!pullRef.contains("@")) {
            int idx = pullRef.lastIndexOf(58);
            if (idx > 0 && !pullRef.substring(idx + 1).contains("/")) {
                fromImage = pullRef.substring(0, idx);
                tag = pullRef.substring(idx + 1);
            } else {
                tag = "latest";
            }
        }
        try (InputStream stream = client.pullImageStream(fromImage, tag, this.registryAuthHeader(registryId));){
            String line;
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            while ((line = reader.readLine()) != null) {
                JsonNode node;
                if (line.isBlank()) continue;
                try {
                    node = this.objectMapper.readTree(line);
                }
                catch (Exception e) {
                    continue;
                }
                JsonNode errorDetail = node.path("errorDetail");
                if (errorDetail.isObject() && !errorDetail.path("message").asText("").isEmpty()) {
                    this.sendEvent(emitter, "error", "\u62c9\u53d6\u5931\u8d25: " + errorDetail.path("message").asText(""));
                    boolean bl = false;
                    return bl;
                }
                if (!node.path("error").asText("").isEmpty()) {
                    this.sendEvent(emitter, "error", "\u62c9\u53d6\u5931\u8d25: " + node.path("error").asText(""));
                    boolean bl = false;
                    return bl;
                }
                String status = node.path("status").asText("");
                String progress = node.path("progress").asText("");
                Object text = status.isEmpty() ? progress : (progress.isEmpty() ? status : status + " " + progress);
                if (((String)text).isBlank()) continue;
                this.sendEvent(emitter, "log", (String)text);
            }
        }
        return true;
    }

    private String registryAuthHeader(String registryId) {
        if (this.isBlank(registryId)) {
            return null;
        }
        try {
            RegistryConfig config = this.registryService.config(registryId);
            if (this.isBlank(config.getUsername()) || this.isBlank(config.getPassword())) {
                return null;
            }
            LinkedHashMap<String, String> auth = new LinkedHashMap<String, String>();
            auth.put("username", config.getUsername().trim());
            auth.put("password", config.getPassword());
            auth.put("serveraddress", this.registryService.loginHost(config));
            return Base64.getEncoder().encodeToString(this.objectMapper.writeValueAsBytes(auth));
        }
        catch (Exception e) {
            log.warn("[docker] \u7ec4\u88c5\u955c\u50cf\u5e93\u51ed\u636e\u5931\u8d25 id={}: {}", (Object)registryId, (Object)e.getMessage());
            return null;
        }
    }

    private Map<String, Object> buildRunSpec(DockerCreateRequest request, String image) {
        LinkedHashMap<String, Object> spec = new LinkedHashMap<String, Object>();
        spec.put("Image", image);
        if (!this.isBlank(request.getCommand())) {
            ArrayList<Object> cmd = new ArrayList<Object>();
            for (String part : request.getCommand().trim().split("\\s+")) {
                cmd.add(part);
            }
            spec.put("Cmd", cmd);
        }
        if (request.getEnv() != null) {
            ArrayList<String> env = new ArrayList<String>();
            for (String item : request.getEnv()) {
                if (this.isBlank(item)) continue;
                env.add(item.trim());
            }
            if (!env.isEmpty()) {
                spec.put("Env", env);
            }
        }
        LinkedHashMap<String, Object> hostConfig = new LinkedHashMap<String, Object>();
        if (request.getVolumes() != null) {
            ArrayList<String> binds = new ArrayList<String>();
            for (String item : request.getVolumes()) {
                if (this.isBlank(item)) continue;
                binds.add(item.trim());
            }
            if (!binds.isEmpty()) {
                hostConfig.put("Binds", binds);
            }
        }
        if (!this.isBlank(request.getNetwork())) {
            hostConfig.put("NetworkMode", request.getNetwork().trim());
        }
        if (!this.isBlank(request.getRestartPolicy())) {
            LinkedHashMap<String, String> restartPolicy = new LinkedHashMap<String, String>();
            restartPolicy.put("Name", request.getRestartPolicy().trim());
            hostConfig.put("RestartPolicy", restartPolicy);
        }
        if (request.getPorts() != null) {
            LinkedHashMap exposed = new LinkedHashMap();
            LinkedHashMap bindings = new LinkedHashMap();
            for (String item : request.getPorts()) {
                String[] pair;
                if (this.isBlank(item)) continue;
                String value = item.trim();
                String proto = "tcp";
                int slash = value.indexOf(47);
                if (slash > 0) {
                    proto = value.substring(slash + 1);
                    value = value.substring(0, slash);
                }
                if ((pair = value.split(":")).length != 2) continue;
                String key = pair[1] + "/" + proto;
                exposed.put((CallSite)((Object)key), new LinkedHashMap());
                LinkedHashMap<String, String> binding = new LinkedHashMap<String, String>();
                binding.put("HostIp", "");
                binding.put("HostPort", pair[0]);
                ArrayList<LinkedHashMap<String, String>> list = new ArrayList<LinkedHashMap<String, String>>();
                list.add(binding);
                bindings.put((CallSite)((Object)key), list);
            }
            if (!exposed.isEmpty()) {
                spec.put("ExposedPorts", exposed);
                hostConfig.put("PortBindings", bindings);
            }
        }
        if (!hostConfig.isEmpty()) {
            spec.put("HostConfig", hostConfig);
        }
        return spec;
    }

    private Map<String, Object> optionMap(List<String> options) {
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        if (options == null) {
            return out;
        }
        for (String option : options) {
            int idx;
            if (this.isBlank(option) || (idx = option.indexOf(61)) <= 0) continue;
            out.put(option.substring(0, idx).trim(), option.substring(idx + 1).trim());
        }
        return out;
    }

    private boolean isVolumeLabelOption(String option) {
        if (this.isBlank(option)) {
            return false;
        }
        int idx = option.indexOf(61);
        return idx > 0 && "label".equalsIgnoreCase(option.substring(0, idx).trim());
    }

    private void splitVolumeOptions(List<String> options, Map<String, Object> optionsOut, Map<String, Object> labelsOut) {
        if (options == null) {
            return;
        }
        for (String option : options) {
            int idx;
            if (this.isBlank(option) || (idx = option.indexOf(61)) <= 0) continue;
            String key = option.substring(0, idx).trim();
            String value = option.substring(idx + 1).trim();
            if ("label".equalsIgnoreCase(key)) {
                labelsOut.put(key, value);
                continue;
            }
            optionsOut.put(key, value);
        }
    }

    private String apiPortSummary(JsonNode ports) {
        if (ports == null || !ports.isArray() || ports.isEmpty()) {
            return "";
        }
        ArrayList<CallSite> parts = new ArrayList<CallSite>();
        for (JsonNode port : ports) {
            String ip = port.path("IP").asText("");
            long publicPort = port.path("PublicPort").asLong(0L);
            long privatePort = port.path("PrivatePort").asLong(0L);
            String type = port.path("Type").asText("tcp");
            if (publicPort > 0L) {
                parts.add((CallSite)((Object)(ip + ":" + publicPort + "->" + privatePort + "/" + type)));
                continue;
            }
            parts.add((CallSite)((Object)(privatePort + "/" + type)));
        }
        return String.join((CharSequence)", ", parts);
    }

    private List<String> fieldNames(JsonNode objectNode) {
        ArrayList<String> names = new ArrayList<String>();
        if (objectNode != null && objectNode.isObject()) {
            objectNode.fields().forEachRemaining(entry -> names.add((String)entry.getKey()));
        }
        return names;
    }

    private String relativeTime(long epochSeconds) {
        long days;
        if (epochSeconds <= 0L) {
            return "";
        }
        long seconds = Math.max(0L, Instant.now().getEpochSecond() - epochSeconds);
        if (seconds < 60L) {
            return seconds + (seconds == 1L ? " second ago" : " seconds ago");
        }
        long minutes = seconds / 60L;
        if (minutes < 60L) {
            return minutes + (minutes == 1L ? " minute ago" : " minutes ago");
        }
        long hours = minutes / 60L;
        if (hours < 24L) {
            return hours + (hours == 1L ? " hour ago" : " hours ago");
        }
        return days + ((days = hours / 24L) == 1L ? " day ago" : " days ago");
    }

    private String epochToIso(long epochSeconds) {
        if (epochSeconds <= 0L) {
            return "";
        }
        return API_ISO_FORMAT.format(Instant.ofEpochSecond(epochSeconds));
    }

    private String humanSize(long bytes) {
        int unit;
        if (bytes <= 0L) {
            return "0B";
        }
        String[] units = new String[]{"B", "kB", "MB", "GB", "TB", "PB"};
        double value = bytes;
        for (unit = 0; value >= 1000.0 && unit < units.length - 1; value /= 1000.0, ++unit) {
        }
        if (unit == 0) {
            return (long)value + units[0];
        }
        return String.format(Locale.ROOT, "%.1f%s", value, units[unit]);
    }

    private JsonNode parseSingleObject(String stdout, String what) throws Exception {
        JsonNode node = this.objectMapper.readTree(stdout);
        if (node.isArray() && node.size() > 0) {
            return node.get(0);
        }
        if (node.isObject()) {
            return node;
        }
        return MissingNode.getInstance();
    }

    private ReturnResult<Map<String, Object>> parseNetworkInspect(Long hostId, String name) throws Exception {
        DockerExecResult result = this.execRemote(hostId, "docker network inspect " + this.shQuote(name) + " --format '{{json .}}'");
        if (result.exitCode() != 0) {
            return ReturnResult.error((String)("\u67e5\u8be2\u7f51\u7edc\u521b\u5efa\u7ed3\u679c\u5931\u8d25: " + this.truncate(result.stdout() + result.stderr())));
        }
        JsonNode node = this.parseSingleObject(result.stdout(), "\u7f51\u7edc");
        if (node.isMissingNode()) {
            return ReturnResult.error((String)"\u7f51\u7edc\u521b\u5efa\u7ed3\u679c\u65e0\u6cd5\u89e3\u6790");
        }
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", node.path("Id").asText(""));
        out.put("name", node.path("Name").asText(""));
        out.put("driver", node.path("Driver").asText(""));
        out.put("scope", node.path("Scope").asText(""));
        out.put("labels", this.toLabelMap(node.path("Labels")));
        return ReturnResult.ok(out);
    }

    private ReturnResult<Map<String, Object>> parseVolumeInspect(Long hostId, String name) throws Exception {
        DockerExecResult result = this.execRemote(hostId, "docker volume inspect " + this.shQuote(name) + " --format '{{json .}}'");
        if (result.exitCode() != 0) {
            return ReturnResult.error((String)("\u67e5\u8be2\u5377\u521b\u5efa\u7ed3\u679c\u5931\u8d25: " + this.truncate(result.stdout() + result.stderr())));
        }
        JsonNode node = this.parseSingleObject(result.stdout(), "\u5377");
        if (node.isMissingNode()) {
            return ReturnResult.error((String)"\u5377\u521b\u5efa\u7ed3\u679c\u65e0\u6cd5\u89e3\u6790");
        }
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("name", node.path("Name").asText(""));
        out.put("driver", node.path("Driver").asText(""));
        out.put("mountpoint", node.path("Mountpoint").asText(""));
        out.put("labels", this.toLabelMap(node.path("Labels")));
        return ReturnResult.ok(out);
    }

    private Map<String, Object> toLabelMap(JsonNode node) {
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        if (node == null || !node.isObject()) {
            return out;
        }
        node.fields().forEachRemaining(e -> out.put((String)e.getKey(), ((JsonNode)e.getValue()).asText("")));
        return out;
    }

    private boolean loginRegistry(SshSessions.Handle handle, SseEmitter emitter, String registryId) {
        if (this.isBlank(registryId)) {
            return true;
        }
        RegistryConfig config = this.registryService.config(registryId);
        if (this.isBlank(config.getUsername()) || this.isBlank(config.getPassword())) {
            return true;
        }
        String host = this.registryService.loginHost(config);
        this.sendEvent(emitter, "step", "\u767b\u5f55\u955c\u50cf\u5e93 " + this.safe(config.getName()));
        try {
            int code = handle.client().exec().command(this.buildLoginCommand(config, host) + " 2>&1").stream(line -> this.sendEvent(emitter, "log", (String)line)).exitCode();
            if (code != 0) {
                this.sendEvent(emitter, "error", "\u767b\u5f55\u955c\u50cf\u5e93\u5931\u8d25\uff08\u9000\u51fa\u7801 " + code + "\uff09: " + host);
                return false;
            }
            return true;
        }
        catch (Exception e) {
            log.warn("[docker] \u767b\u5f55\u955c\u50cf\u5e93\u5931\u8d25 id={}: {}", (Object)registryId, (Object)e.getMessage());
            this.sendEvent(emitter, "error", "\u767b\u5f55\u955c\u50cf\u5e93\u5931\u8d25: " + e.getMessage());
            return false;
        }
    }

    private String buildLoginCommand(RegistryConfig config, String host) {
        String password = this.safe(config.getPassword()).replace("\r", "").replace("\n", "");
        return "docker login -u " + this.shQuote(config.getUsername().trim()) + " --password-stdin " + this.shQuote(host) + " <<'CHUA_DOCKER_LOGIN_EOF'\n" + password + "\nCHUA_DOCKER_LOGIN_EOF";
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void execStream(Long hostId, SseEmitter emitter, String step, String command, String done) {
        SshSessions.Handle[] handleRef = new SshSessions.Handle[1];
        try {
            SshSessions.Handle handle;
            DockerHostContext host = this.requireHost(hostId);
            if (this.isLocalHost(host)) {
                this.execStreamLocal(hostId, emitter, step, command, done);
                return;
            }
            this.ensurePosix(hostId);
            handleRef[0] = handle = this.openSsh(host);
            this.sendEvent(emitter, "step", step);
            String[] lastLine = new String[1];
            int code = handle.client().exec().command(command).stream(line -> {
                lastLine[0] = line;
                this.sendEvent(emitter, "log", (String)line);
            }).exitCode();
            if (code == 0) {
                this.sendEvent(emitter, "done", done);
            } else {
                this.sendEvent(emitter, "error", "\u6267\u884c\u5931\u8d25\uff08\u9000\u51fa\u7801 " + code + "\uff09: " + this.safe(lastLine[0]));
            }
            emitter.complete();
        }
        catch (UnsupportedOperationException e) {
            this.sendEvent(emitter, "error", e.getMessage());
            emitter.complete();
        }
        catch (Exception e) {
            log.warn("[docker] \u6d41\u5f0f\u547d\u4ee4\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, step, e.getMessage()});
            this.sendEvent(emitter, "error", "\u6267\u884c\u5931\u8d25: " + e.getMessage());
            emitter.complete();
        }
        finally {
            if (handleRef[0] != null) {
                handleRef[0].close();
            }
        }
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private void execStreamLocal(Long hostId, SseEmitter emitter, String step, String command, String done) {
        LocalDockerExecutor.FollowHandle[] followRef = new LocalDockerExecutor.FollowHandle[1];
        try {
            LocalDockerExecutor.FollowHandle follow;
            this.sendEvent(emitter, "step", step);
            String[] lastLine = new String[1];
            followRef[0] = follow = this.localExecutor.follow(command, line -> {
                lastLine[0] = line;
                this.sendEvent(emitter, "log", (String)line);
            });
            Integer code = this.awaitFollow(follow, 300);
            if (code == null) {
                this.sendEvent(emitter, "error", "\u6267\u884c\u8d85\u65f6\uff08300s\uff09: " + step);
            } else if (code == 0) {
                this.sendEvent(emitter, "done", done);
            } else {
                this.sendEvent(emitter, "error", "\u6267\u884c\u5931\u8d25\uff08\u9000\u51fa\u7801 " + code + "\uff09: " + this.safe(lastLine[0]));
            }
            emitter.complete();
        }
        catch (Exception e) {
            log.warn("[docker] \u6d41\u5f0f\u547d\u4ee4\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, step, e.getMessage()});
            this.sendEvent(emitter, "error", "\u6267\u884c\u5931\u8d25: " + e.getMessage());
            emitter.complete();
        }
        finally {
            if (followRef[0] != null) {
                followRef[0].close();
            }
        }
    }

    private Integer awaitFollow(LocalDockerExecutor.FollowHandle follow, int timeoutSeconds) {
        try {
            return CompletableFuture.supplyAsync(follow::await).get(timeoutSeconds, TimeUnit.SECONDS);
        }
        catch (TimeoutException e) {
            follow.close();
            return null;
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            follow.close();
            return null;
        }
        catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new IllegalStateException("\u672c\u673a\u547d\u4ee4\u7b49\u5f85\u5931\u8d25: " + cause.getMessage(), cause);
        }
    }

    private void runContainerLocal(Long hostId, SseEmitter emitter, DockerCreateRequest request, String pullRef, String run) {
        try {
            if (!Boolean.FALSE.equals(request.getPull())) {
                if (!this.loginRegistryLocal(emitter, request.getRegistryId())) {
                    emitter.complete();
                    return;
                }
                this.sendEvent(emitter, "step", "\u62c9\u53d6\u955c\u50cf " + pullRef);
                String[] pullLast = new String[1];
                LocalDockerExecutor.FollowHandle pull = this.localExecutor.follow("docker pull " + this.shQuote(pullRef) + " 2>&1", line -> {
                    pullLast[0] = line;
                    this.sendEvent(emitter, "log", (String)line);
                });
                Integer pullCode = this.awaitFollow(pull, 1800);
                if (pullCode == null) {
                    this.sendEvent(emitter, "error", "\u62c9\u53d6\u955c\u50cf\u8d85\u65f6\uff081800s\uff09\uff0c\u8bf7\u786e\u8ba4\u955c\u50cf\u540d\u4e0e\u7f51\u7edc");
                    emitter.complete();
                    return;
                }
                if (pullCode != 0) {
                    this.sendEvent(emitter, "error", "\u62c9\u53d6\u955c\u50cf\u5931\u8d25\uff08\u9000\u51fa\u7801 " + pullCode + "\uff09\uff0c\u8bf7\u786e\u8ba4\u955c\u50cf\u540d\u4e0e\u7f51\u7edc");
                    emitter.complete();
                    return;
                }
            }
            this.sendEvent(emitter, "step", "\u521b\u5efa\u5e76\u542f\u52a8\u5bb9\u5668");
            String[] lastLine = new String[1];
            LocalDockerExecutor.FollowHandle follow = this.localExecutor.follow(run + " 2>&1", line -> {
                lastLine[0] = line;
                this.sendEvent(emitter, "log", (String)line);
            });
            Integer runCode = this.awaitFollow(follow, 300);
            if (runCode == null) {
                this.sendEvent(emitter, "error", "\u521b\u5efa\u5bb9\u5668\u8d85\u65f6\uff08300s\uff09");
                emitter.complete();
                return;
            }
            if (runCode != 0) {
                this.sendEvent(emitter, "error", "\u521b\u5efa\u5bb9\u5668\u5931\u8d25\uff08\u9000\u51fa\u7801 " + runCode + "\uff09: " + this.safe(lastLine[0]));
                emitter.complete();
                return;
            }
            this.sendEvent(emitter, "done", this.safe(lastLine[0]).trim());
            emitter.complete();
        }
        catch (IllegalArgumentException | IllegalStateException e) {
            this.sendEvent(emitter, "error", e.getMessage());
            emitter.complete();
        }
        catch (Exception e) {
            log.warn("[docker] \u672c\u673a\u521b\u5efa\u5bb9\u5668\u5931\u8d25 hostId={}: {}", (Object)hostId, (Object)e.getMessage());
            this.sendEvent(emitter, "error", "\u521b\u5efa\u5bb9\u5668\u5931\u8d25: " + e.getMessage());
            emitter.complete();
        }
    }

    private void streamContainerLogsLocal(Long hostId, SseEmitter emitter, String sessionId, String id, Integer tail) {
        block2: {
            LocalDockerExecutor.FollowHandle[] followRef = new LocalDockerExecutor.FollowHandle[1];
            try {
                LocalDockerExecutor.FollowHandle follow;
                int lines = tail == null || tail < 1 ? 100 : tail;
                String cmd = "docker logs -f --tail " + lines + " " + this.shellSafe(id) + " 2>&1";
                followRef[0] = follow = this.localExecutor.follow(cmd, line -> {
                    if (!this.sendEvent(emitter, "log", (String)line) && followRef[0] != null) {
                        followRef[0].close();
                    }
                });
                Thread watcher = new Thread(follow::await, "docker-local-logs-" + sessionId);
                watcher.setDaemon(true);
                watcher.start();
                Runnable cleanup = follow::close;
                emitter.onCompletion(cleanup);
                emitter.onTimeout(cleanup);
                emitter.onError(e -> cleanup.run());
                this.sendEvent(emitter, "session", sessionId);
            }
            catch (Exception e2) {
                log.warn("[docker] \u65e5\u5fd7\u6d41\u5931\u8d25 hostId={} {}: {}", new Object[]{hostId, id, e2.getMessage()});
                this.sendEvent(emitter, "error", "\u65e5\u5fd7\u6d41\u542f\u52a8\u5931\u8d25: " + e2.getMessage());
                emitter.complete();
                if (followRef[0] == null) break block2;
                followRef[0].close();
            }
        }
    }

    private boolean loginRegistryLocal(SseEmitter emitter, String registryId) {
        if (this.isBlank(registryId)) {
            return true;
        }
        RegistryConfig config = this.registryService.config(registryId);
        if (this.isBlank(config.getUsername()) || this.isBlank(config.getPassword())) {
            return true;
        }
        String host = this.registryService.loginHost(config);
        this.sendEvent(emitter, "step", "\u767b\u5f55\u955c\u50cf\u5e93 " + this.safe(config.getName()));
        try {
            DockerExecResult result = this.localExecutor.login(config.getUsername().trim(), host, config.getPassword(), line -> this.sendEvent(emitter, "log", (String)line));
            if (result.exitCode() != 0) {
                String detail = result.stderr() == null || result.stderr().isBlank() ? result.stdout() : result.stderr();
                String extra = detail == null || detail.isBlank() ? "" : " \u2014 " + this.truncate(detail.trim());
                this.sendEvent(emitter, "error", "\u767b\u5f55\u955c\u50cf\u5e93\u5931\u8d25\uff08\u9000\u51fa\u7801 " + result.exitCode() + "\uff09: " + host + extra);
                return false;
            }
            return true;
        }
        catch (Exception e) {
            log.warn("[docker] \u767b\u5f55\u955c\u50cf\u5e93\u5931\u8d25 id={}: {}", (Object)registryId, (Object)e.getMessage());
            this.sendEvent(emitter, "error", "\u767b\u5f55\u955c\u50cf\u5e93\u5931\u8d25: " + e.getMessage());
            return false;
        }
    }

    private String buildRunCommand(DockerCreateRequest request, String image) {
        String value;
        StringBuilder sb = new StringBuilder("docker run -d");
        if (!this.isBlank(request.getName())) {
            String name = request.getName().trim();
            if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
                throw new IllegalArgumentException("\u5bb9\u5668\u540d\u53ea\u5141\u8bb8\u5b57\u6bcd\u3001\u6570\u5b57\u3001\u4e0b\u5212\u7ebf\u3001\u70b9\u4e0e\u8fde\u5b57\u7b26: " + name);
            }
            sb.append(" --name ").append(this.shQuote(name));
        }
        if (!this.isBlank(request.getRestartPolicy())) {
            String policy = request.getRestartPolicy().trim();
            if (!List.of("no", "always", "unless-stopped", "on-failure").contains(policy)) {
                throw new IllegalArgumentException("\u91cd\u542f\u7b56\u7565\u4e0d\u5408\u6cd5: " + policy);
            }
            sb.append(" --restart ").append(policy);
        }
        if (!this.isBlank(request.getNetwork())) {
            String network = request.getNetwork().trim();
            if (!network.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
                throw new IllegalArgumentException("\u7f51\u7edc\u540d\u4e0d\u5408\u6cd5: " + network);
            }
            sb.append(" --network ").append(this.shQuote(network));
        }
        if (request.getPorts() != null) {
            for (String port : request.getPorts()) {
                if (this.isBlank(port)) continue;
                value = port.trim();
                if (!value.matches("\\d{1,5}:\\d{1,5}(/(tcp|udp))?")) {
                    throw new IllegalArgumentException("\u7aef\u53e3\u6620\u5c04\u683c\u5f0f\u5e94\u4e3a \u5bbf\u4e3b\u7aef\u53e3:\u5bb9\u5668\u7aef\u53e3[/tcp|udp]: " + value);
                }
                sb.append(" -p ").append(value);
            }
        }
        if (request.getEnv() != null) {
            for (String env : request.getEnv()) {
                if (this.isBlank(env)) continue;
                value = env.trim();
                if (!value.matches("[A-Za-z_][A-Za-z0-9_]*=.*")) {
                    throw new IllegalArgumentException("\u73af\u5883\u53d8\u91cf\u683c\u5f0f\u5e94\u4e3a KEY=VALUE: " + value);
                }
                sb.append(" -e ").append(this.shQuote(value));
            }
        }
        if (request.getVolumes() != null) {
            for (String volume : request.getVolumes()) {
                if (this.isBlank(volume)) continue;
                value = volume.trim();
                if (!value.matches("[^:\\s]+:[^:\\s]+")) {
                    throw new IllegalArgumentException("\u5377\u6620\u5c04\u683c\u5f0f\u5e94\u4e3a \u5bbf\u4e3b\u8def\u5f84:\u5bb9\u5668\u8def\u5f84: " + value);
                }
                sb.append(" -v ").append(this.shQuote(value));
            }
        }
        sb.append(' ').append(this.shQuote(image));
        if (!this.isBlank(request.getCommand())) {
            for (String part : request.getCommand().trim().split("\\s+")) {
                sb.append(' ').append(this.shQuote(part));
            }
        }
        return sb.toString();
    }

    private Map<String, Object> parseInspect(JsonNode node) {
        LinkedHashMap<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("id", node.path("Id").asText(""));
        out.put("name", this.stripSlash(node.path("Name").asText("")));
        out.put("created", this.toIso(node.path("Created").asText("")));
        out.put("platform", node.path("Platform").asText(""));
        out.put("image", node.path("Config").path("Image").asText(""));
        out.put("imageId", node.path("Image").asText(""));
        out.put("restartCount", node.path("RestartCount").asInt(0));
        out.put("logPath", node.path("LogPath").asText(""));
        JsonNode state = node.path("State");
        LinkedHashMap<String, Object> stateView = new LinkedHashMap<String, Object>();
        stateView.put("status", state.path("Status").asText(""));
        stateView.put("running", state.path("Running").asBoolean(false));
        stateView.put("paused", state.path("Paused").asBoolean(false));
        stateView.put("exitCode", state.path("ExitCode").asInt(0));
        stateView.put("startedAt", this.toIso(state.path("StartedAt").asText("")));
        stateView.put("finishedAt", this.toIso(state.path("FinishedAt").asText("")));
        stateView.put("pid", state.path("Pid").asInt(0));
        String health = "";
        if (state.path("Health").isObject()) {
            health = state.path("Health").path("Status").asText("");
        }
        stateView.put("health", health);
        out.put("state", stateView);
        JsonNode config = node.path("Config");
        out.put("cmd", this.toTextList(config.path("Cmd")));
        out.put("entrypoint", this.toTextList(config.path("Entrypoint")));
        out.put("workingDir", config.path("WorkingDir").asText(""));
        out.put("env", this.toTextList(config.path("Env")));
        out.put("labels", this.toTextList(config.path("Labels")));
        JsonNode hostConfig = node.path("HostConfig");
        out.put("networkMode", hostConfig.path("NetworkMode").asText(""));
        out.put("restartPolicy", hostConfig.path("RestartPolicy").path("Name").asText(""));
        out.put("autoRemove", hostConfig.path("AutoRemove").asBoolean(false));
        ArrayList ports = new ArrayList();
        JsonNode portNode = node.path("NetworkSettings").path("Ports");
        if (portNode.isObject()) {
            portNode.fields().forEachRemaining(entry -> {
                String containerPort = (String)entry.getKey();
                JsonNode bindings = (JsonNode)entry.getValue();
                if (bindings == null || !bindings.isArray() || bindings.isEmpty()) {
                    LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
                    item.put("container", containerPort);
                    item.put("host", "");
                    item.put("hostIp", "");
                    ports.add(item);
                    return;
                }
                for (JsonNode binding : bindings) {
                    LinkedHashMap<String, String> item = new LinkedHashMap<String, String>();
                    item.put("container", containerPort);
                    item.put("host", binding.path("HostPort").asText(""));
                    item.put("hostIp", binding.path("HostIp").asText(""));
                    ports.add(item);
                }
            });
        }
        out.put("ports", ports);
        ArrayList mounts = new ArrayList();
        for (JsonNode mount : node.path("Mounts")) {
            LinkedHashMap<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("type", mount.path("Type").asText(""));
            item.put("source", mount.path("Source").asText(""));
            item.put("destination", mount.path("Destination").asText(""));
            item.put("mode", mount.path("Mode").asText(""));
            item.put("rw", mount.path("RW").asBoolean(true));
            mounts.add(item);
        }
        out.put("mounts", mounts);
        ArrayList networks = new ArrayList();
        JsonNode networkNode = node.path("NetworkSettings").path("Networks");
        if (networkNode.isObject()) {
            networkNode.fields().forEachRemaining(entry -> {
                LinkedHashMap item = new LinkedHashMap();
                item.put("name", entry.getKey());
                item.put("ip", ((JsonNode)entry.getValue()).path("IPAddress").asText(""));
                item.put("gateway", ((JsonNode)entry.getValue()).path("Gateway").asText(""));
                item.put("mac", ((JsonNode)entry.getValue()).path("MacAddress").asText(""));
                networks.add(item);
            });
        }
        out.put("networks", networks);
        return out;
    }

    private DockerHostContext requireHost(Long hostId) {
        return this.hostContexts.require(hostId);
    }

    private SshSessions.Handle openSsh(DockerHostContext host) throws IOException {
        return SshSessions.open((String)host.address(), (Integer)host.port(), (String)host.username(), (String)host.password(), (String)host.privateKey());
    }

    private void ensurePosix(Long hostId) {
        DockerHostContext host = this.requireHost(hostId);
        if (this.isLocalHost(host)) {
            return;
        }
        if (host.isWindows()) {
            throw new UnsupportedOperationException("\u8be5\u4e3b\u673a\u4e3a Windows\uff0c\u6682\u4e0d\u652f\u6301 Docker \u7ba1\u7406");
        }
    }

    private boolean isLocalHost(DockerHostContext host) {
        return host != null && host.isLocal();
    }

    /*
     * WARNING - Removed try catching itself - possible behaviour change.
     */
    private DockerExecResult execRemote(Long hostId, String command) throws Exception {
        DockerHostContext host = this.requireHost(hostId);
        if (host == null) {
            throw new IllegalStateException("\u4e3b\u673a\u4e0d\u5b58\u5728: " + hostId);
        }
        if (this.isLocalHost(host)) {
            return this.localExecutor.exec(command, 30, null);
        }
        try (SshSessions.Handle handle = null;){
            handle = this.openSsh(host);
            SshClient.ExecResult result = handle.client().exec().command(command).execute();
            DockerExecResult dockerExecResult = new DockerExecResult(result.exitCode(), result.stdout(), result.stderr());
            return dockerExecResult;
        }
    }

    private <T> ReturnResult<T> dockerFail(DockerExecResult result) {
        String err = result.stderr() == null || result.stderr().isBlank() ? result.stdout() : result.stderr();
        String low = (err = err == null ? "" : err.trim()).toLowerCase();
        if (low.contains("command not found") || low.contains("no such file") || low.contains("not found:dockerd") || low.contains("cannot connect to the docker daemon")) {
            return ReturnResult.error((String)("\u4e3b\u673a\u672a\u5b89\u88c5\u6216\u672a\u542f\u52a8 Docker" + (String)(err.isBlank() ? "" : ": " + this.truncate(err))));
        }
        return ReturnResult.error((String)("Docker \u6267\u884c\u5931\u8d25: " + (String)(err.isBlank() ? "\u9000\u51fa\u7801 " + result.exitCode() : this.truncate(err))));
    }

    private String shQuote(String value) {
        return "'" + (value == null ? "" : value.replace("'", "'\\''")) + "'";
    }

    private String shellSafe(String value) {
        return value == null ? "" : value.replaceAll("[^a-zA-Z0-9._:-]", "");
    }

    private boolean sendEvent(SseEmitter emitter, String name, String data) {
        try {
            emitter.send(SseEmitter.event().name(name).data((Object)(data == null ? "" : data), MediaType.TEXT_PLAIN));
            return true;
        }
        catch (IOException | IllegalStateException e) {
            return false;
        }
    }

    private List<String> toTextList(JsonNode node) {
        ArrayList<String> list = new ArrayList<String>();
        if (node == null || node.isMissingNode() || node.isNull()) {
            return list;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                list.add(item.asText(""));
            }
            return list;
        }
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> list.add((String)entry.getKey() + "=" + ((JsonNode)entry.getValue()).asText("")));
            return list;
        }
        return list;
    }

    private List<String> splitLines(String stdout) {
        ArrayList<String> lines = new ArrayList<String>();
        if (stdout == null) {
            return lines;
        }
        for (String line : stdout.split("\n")) {
            if (line.isBlank()) continue;
            lines.add(line.trim());
        }
        return lines;
    }

    private String firstName(String names) {
        if (names == null || names.isBlank()) {
            return "";
        }
        return this.stripSlash(names.split(",")[0].trim());
    }

    private String stripSlash(String name) {
        if (name == null) {
            return "";
        }
        return name.startsWith("/") ? name.substring(1) : name;
    }

    private String toIso(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String body = raw;
        int dot = body.indexOf(46);
        if (dot > 0) {
            body = body.substring(0, dot);
        }
        if (body.length() > 19) {
            body = body.substring(0, 19);
        }
        return body.replace(' ', 'T');
    }

    private String truncate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > 65536 ? text.substring(0, 65536) + "\u2026" : text;
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @Generated
    public DockerServiceImpl(DockerHostContextCache hostContexts, LocalDockerExecutor localExecutor, RegistryService registryService, TemplateService templateService) {
        this.hostContexts = hostContexts;
        this.localExecutor = localExecutor;
        this.registryService = registryService;
        this.templateService = templateService;
    }

    private static final class ExecSession {
        private final String sessionId;
        private final DockerTerminal terminal;
        private final SshSessions.Handle handle;
        private final Long hostId;

        private ExecSession(String sessionId, DockerTerminal terminal, SshSessions.Handle handle, Long hostId) {
            this.sessionId = sessionId;
            this.terminal = terminal;
            this.handle = handle;
            this.hostId = hostId;
        }
    }
}

