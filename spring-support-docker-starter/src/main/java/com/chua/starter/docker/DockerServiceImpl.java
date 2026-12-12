package com.chua.starter.docker;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.ssh.support.client.SshSessions;
import com.chua.ssh.support.client.SshClient.ExecResult;
import com.chua.ssh.support.client.SshClient.StreamHandle;
import com.chua.ssh.support.client.SshClient.TerminalOperation;
import com.chua.ssh.support.client.SshSessions.Handle;
import com.chua.starter.common.support.log.MdcWrap;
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
public class DockerServiceImpl implements DockerService {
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
   private final Map<String, DockerServiceImpl.ExecSession> execSessions = new ConcurrentHashMap<>();

   @Override
   public ReturnResult<Map<String, Object>> capability(Long hostId) {
      Map<String, Object> out = new LinkedHashMap<>();
      out.put("installed", false);
      out.put("version", null);
      out.put("compose", false);
      out.put("runtime", "docker");

      try {
         DockerHostContext host = this.requireHost(hostId);
         if (!DockerChannel.isApiMode(host)) {
            this.ensurePosix(hostId);
            DockerExecResult probe = this.execRemote(hostId, "docker version --format '{{.Server.Version}}' 2>/dev/null");
            String version = probe.exitCode() == 0 ? probe.stdout().trim() : "";
            if (version.isEmpty()) {
               return ReturnResult.ok(out);
            } else {
               DockerExecResult compose = this.execRemote(hostId, "docker compose version >/dev/null 2>&1");
               out.put("installed", true);
               out.put("version", version);
               out.put("compose", compose.exitCode() == 0);
               return ReturnResult.ok(out);
            }
         } else {
            try {
               String version = DockerChannel.client(host).version();
               out.put("installed", version != null && !version.isBlank());
               out.put("version", version);
            } catch (Exception var7) {
               log.warn("[docker] API 通道能力探测失败 hostId={}: {}", hostId, var7.getMessage());
            }

            return ReturnResult.ok(out);
         }
      } catch (UnsupportedOperationException var8) {
         return ReturnResult.ok(out);
      } catch (Exception var9) {
         log.warn("[docker] 能力探测失败 hostId={}: {}", hostId, var9.getMessage());
         return ReturnResult.ok(out);
      }
   }

   @Override
   public ReturnResult<List<Map<String, Object>>> containers(Long hostId, Boolean all) {
      try {
         DockerHostContext host = this.requireHost(hostId);
         if (DockerChannel.isApiMode(host)) {
            return ReturnResult.ok(this.apiContainers(DockerChannel.client(host).listContainersRaw(!Boolean.FALSE.equals(all))));
         } else {
            this.ensurePosix(hostId);
            String flag = Boolean.FALSE.equals(all) ? "" : " -a";
            DockerExecResult result = this.execRemote(hostId, "docker ps" + flag + " --format '{{json .}}'");
            if (result.exitCode() != 0) {
               return this.dockerFail(result);
            } else {
               List<Map<String, Object>> list = new ArrayList<>();

               for (String line : this.splitLines(result.stdout())) {
                  JsonNode node = this.objectMapper.readTree(line);
                  Map<String, Object> item = new LinkedHashMap<>();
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
         }
      } catch (UnsupportedOperationException var12) {
         return ReturnResult.error(var12.getMessage());
      } catch (Exception var13) {
         log.warn("[docker] 容器列表失败 hostId={}: {}", hostId, var13.getMessage());
         return ReturnResult.error("读取容器列表失败: " + var13.getMessage());
      }
   }

   @Override
   public ReturnResult<Map<String, Object>> containerDetail(Long hostId, String id) {
      if (this.isBlank(id)) {
         return ReturnResult.error("容器标识不能为空");
      } else {
         try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
               return ReturnResult.ok(this.parseInspect(DockerChannel.client(host).inspectContainerRaw(id)));
            } else {
               this.ensurePosix(hostId);
               DockerExecResult result = this.execRemote(hostId, "docker inspect " + this.shellSafe(id) + " 2>&1");
               if (result.exitCode() != 0) {
                  return this.dockerFail(result);
               } else {
                  JsonNode root = this.objectMapper.readTree(result.stdout());
                  JsonNode node = root.isArray() && root.size() > 0 ? root.get(0) : root;
                  return ReturnResult.ok(this.parseInspect(node));
               }
            }
         } catch (UnsupportedOperationException var7) {
            return ReturnResult.error(var7.getMessage());
         } catch (Exception var8) {
            log.warn("[docker] 容器详情失败 hostId={} {}: {}", new Object[]{hostId, id, var8.getMessage()});
            return ReturnResult.error("读取容器详情失败: " + var8.getMessage());
         }
      }
   }

   @Override
   public ReturnResult<Boolean> containerAction(Long hostId, String id, String action) {
      try {
         if (!List.of("start", "stop", "restart", "pause", "unpause", "kill").contains(action)) {
            return ReturnResult.error("不支持的操作: " + action);
         } else {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
               DockerChannel.client(host).containerAction(id, action);
               return ReturnResult.ok(true);
            } else {
               this.ensurePosix(hostId);
               DockerExecResult result = this.execRemote(hostId, "docker " + action + " " + this.shellSafe(id) + " 2>&1");
               return result.exitCode() != 0 ? this.dockerFail(result) : ReturnResult.ok(true);
            }
         }
      } catch (UnsupportedOperationException var6) {
         return ReturnResult.error(var6.getMessage());
      } catch (Exception var7) {
         log.warn("[docker] 容器操作失败 hostId={} {} {}: {}", new Object[]{hostId, id, action, var7.getMessage()});
         return ReturnResult.error("操作失败: " + var7.getMessage());
      }
   }

   @Override
   public ReturnResult<Boolean> removeContainer(Long hostId, String id, Boolean force) {
      try {
         DockerHostContext host = this.requireHost(hostId);
         if (DockerChannel.isApiMode(host)) {
            DockerChannel.client(host).removeContainer(id, Boolean.TRUE.equals(force));
            return ReturnResult.ok(true);
         } else {
            this.ensurePosix(hostId);
            String flag = Boolean.TRUE.equals(force) ? " -f" : "";
            DockerExecResult result = this.execRemote(hostId, "docker rm" + flag + " " + this.shellSafe(id) + " 2>&1");
            return result.exitCode() != 0 ? this.dockerFail(result) : ReturnResult.ok(true);
         }
      } catch (UnsupportedOperationException var7) {
         return ReturnResult.error(var7.getMessage());
      } catch (Exception var8) {
         log.warn("[docker] 删除容器失败 hostId={} {}: {}", new Object[]{hostId, id, var8.getMessage()});
         return ReturnResult.error("删除容器失败: " + var8.getMessage());
      }
   }

   @Override
   public SseEmitter removeContainerStream(Long hostId, String id, Boolean force) {
      SseEmitter emitter = new SseEmitter(1800000L);
      CompletableFuture.runAsync(MdcWrap.wrap(() -> {
         if (this.isBlank(id)) {
            this.sendEvent(emitter, "error", "容器标识不能为空");
            emitter.complete();
         } else {
            try {
               DockerHostContext host = this.requireHost(hostId);
               if (DockerChannel.isApiMode(host)) {
                  this.sendEvent(emitter, "step", "卸载容器 " + id);
                  DockerChannel.client(host).removeContainer(id, Boolean.TRUE.equals(force));
                  this.sendEvent(emitter, "done", id);
                  emitter.complete();
                  return;
               }
            } catch (Exception var6) {
               log.warn("[docker] 删除容器失败 hostId={} {}: {}", new Object[]{hostId, id, var6.getMessage()});
               this.sendEvent(emitter, "error", "删除容器失败: " + var6.getMessage());
               emitter.complete();
               return;
            }

            String flag = Boolean.TRUE.equals(force) ? " -f" : "";
            this.execStream(hostId, emitter, "卸载容器 " + id, "docker rm" + flag + " " + this.shellSafe(id) + " 2>&1", id);
         }
      }));
      return emitter;
   }

   @Override
   public SseEmitter runContainer(Long hostId, DockerCreateRequest request) {
      SseEmitter emitter = new SseEmitter(1800000L);
      CompletableFuture.runAsync(
         MdcWrap.wrap(
            () -> {
               Handle[] handleRef = new Handle[1];

               try {
                  try {
                     this.ensurePosix(hostId);
                     if (request == null) {
                        this.sendEvent(emitter, "error", "创建参数不能为空");
                        emitter.complete();
                        return;
                     }

                     this.templateService.fill(request);
                     if (this.isBlank(request.getImage())) {
                        this.sendEvent(emitter, "error", "镜像不能为空");
                        emitter.complete();
                        return;
                     }

                     String image = request.getImage().trim();
                     if (!image.matches("[A-Za-z0-9][A-Za-z0-9._/:@-]*")) {
                        this.sendEvent(emitter, "error", "镜像名不合法: " + image);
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

                     Handle handle = this.openSsh(host);
                     handleRef[0] = handle;
                     if (!Boolean.FALSE.equals(request.getPull())) {
                        if (!this.loginRegistry(handle, emitter, request.getRegistryId())) {
                           emitter.complete();
                           return;
                        }

                        this.sendEvent(emitter, "step", "拉取镜像 " + pullRef);
                        int pullCode = handle.client()
                           .exec()
                           .command("docker pull " + this.shQuote(pullRef) + " 2>&1")
                           .stream(line -> this.sendEvent(emitter, "log", line))
                           .exitCode();
                        if (pullCode != 0) {
                           this.sendEvent(emitter, "error", "拉取镜像失败（退出码 " + pullCode + "），请确认镜像名与网络");
                           emitter.complete();
                           return;
                        }
                     }

                     this.sendEvent(emitter, "step", "创建并启动容器");
                     String[] lastLine = new String[1];
                     int runCode = handle.client().exec().command(run + " 2>&1").stream(line -> {
                        lastLine[0] = line;
                        this.sendEvent(emitter, "log", line);
                     }).exitCode();
                     if (runCode != 0) {
                        this.sendEvent(emitter, "error", "创建容器失败（退出码 " + runCode + "）: " + this.safe(lastLine[0]));
                        emitter.complete();
                        return;
                     }

                     this.sendEvent(emitter, "done", this.safe(lastLine[0]).trim());
                     emitter.complete();
                  } catch (IllegalStateException | IllegalArgumentException var17) {
                     this.sendEvent(emitter, "error", var17.getMessage());
                     emitter.complete();
                  } catch (UnsupportedOperationException var18) {
                     this.sendEvent(emitter, "error", var18.getMessage());
                     emitter.complete();
                  } catch (Exception var19) {
                     log.warn("[docker] 创建容器失败 hostId={}: {}", hostId, var19.getMessage());
                     this.sendEvent(emitter, "error", "创建容器失败: " + var19.getMessage());
                     emitter.complete();
                  }
               } finally {
                  if (handleRef[0] != null) {
                     handleRef[0].close();
                  }
               }
            }
         )
      );
      return emitter;
   }

   @Override
   public ReturnResult<String> containerLogs(Long hostId, String id, Integer tail) {
      try {
         DockerHostContext host = this.requireHost(hostId);
         if (DockerChannel.isApiMode(host)) {
            int lines = tail != null && tail >= 1 ? tail : 200;
            return ReturnResult.ok(this.truncate(DockerChannel.client(host).containerLogs(id, lines)));
         } else {
            this.ensurePosix(hostId);
            int lines = tail != null && tail >= 1 ? tail : 200;
            DockerExecResult result = this.execRemote(hostId, "docker logs --tail " + lines + " " + this.shellSafe(id) + " 2>&1");
            return result.exitCode() != 0 ? this.dockerFail(result) : ReturnResult.ok(this.truncate(result.stdout()));
         }
      } catch (UnsupportedOperationException var7) {
         return ReturnResult.error(var7.getMessage());
      } catch (Exception var8) {
         log.warn("[docker] 容器日志失败 hostId={} {}: {}", new Object[]{hostId, id, var8.getMessage()});
         return ReturnResult.error("读取日志失败: " + var8.getMessage());
      }
   }

   @Override
   public SseEmitter streamContainerLogs(Long hostId, String id, Integer tail) {
      SseEmitter emitter = new SseEmitter(1800000L);
      String sessionId = UUID.randomUUID().toString().replace("-", "");
      CompletableFuture.runAsync(
         MdcWrap.wrap(
            () -> {
               Handle[] handleRef = new Handle[1];

               try {
                  DockerHostContext host = this.requireHost(hostId);
                  if (DockerChannel.isApiMode(host)) {
                     DockerChannel.streamLogsViaApi(
                        DockerChannel.client(host),
                        emitter,
                        sessionId,
                        id,
                        tail,
                        msg -> log.warn("[docker] 日志流失败 hostId={} {}: {}", new Object[]{hostId, id, msg})
                     );
                     return;
                  }

                  if (this.isLocalHost(host)) {
                     this.streamContainerLogsLocal(hostId, emitter, sessionId, id, tail);
                     return;
                  }

                  this.ensurePosix(hostId);
                  Handle handle = this.openSsh(host);
                  handleRef[0] = handle;
                  int lines = tail != null && tail >= 1 ? tail : 100;
                  String cmd = "docker logs -f --tail " + lines + " " + this.shellSafe(id) + " 2>&1";
                  StreamHandle[] streamHandleRef = new StreamHandle[1];
                  StreamHandle streamHandle = handle.client().exec().command(cmd).follow(line -> {
                     if (!this.sendEvent(emitter, "log", line)) {
                        try {
                           streamHandleRef[0].close();
                        } catch (Exception var5x) {
                        }
                     }
                  });
                  streamHandleRef[0] = streamHandle;
                  Runnable cleanup = () -> {
                     try {
                        streamHandle.close();
                     } catch (Exception var3x) {
                     }

                     if (handleRef[0] != null) {
                        handleRef[0].close();
                     }
                  };
                  emitter.onCompletion(cleanup);
                  emitter.onTimeout(cleanup);
                  emitter.onError(ex -> cleanup.run());
                  this.sendEvent(emitter, "session", sessionId);
               } catch (Exception var14) {
                  log.warn("[docker] 日志流失败 hostId={} {}: {}", new Object[]{hostId, id, var14.getMessage()});
                  this.sendEvent(emitter, "error", "日志流启动失败: " + var14.getMessage());
                  emitter.complete();
                  if (handleRef[0] != null) {
                     handleRef[0].close();
                  }
               }
            }
         )
      );
      return emitter;
   }

   @Override
   public SseEmitter execContainer(Long hostId, String id, String command) {
      SseEmitter emitter = new SseEmitter(1800000L);
      String sessionId = UUID.randomUUID().toString().replace("-", "");
      CompletableFuture.runAsync(MdcWrap.wrap(() -> {
         Handle[] handleRef = new Handle[1];
         TerminalOperation[] terminalRef = new TerminalOperation[1];

         try {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
               this.sendEvent(emitter, "error", "当前主机 Docker 为 API 通道，暂不支持进入容器；请将该主机 Docker 通道切换为 CMD 后重试");
               emitter.complete();
               return;
            }

            if (this.isLocalHost(host)) {
               String shell = this.isBlank(command) ? "/bin/sh" : command.trim();
               DockerTerminal[] localTerminalRef = new DockerTerminal[1];
               DockerTerminal localTerminal = this.localExecutor.openTerminal(this.shellSafe(id), shell, data -> {
                  if (!this.sendEvent(emitter, "output", data) && localTerminalRef[0] != null) {
                     localTerminalRef[0].close();
                  }
               }, () -> {
                  this.sendEvent(emitter, "closed", "Session closed");
                  emitter.complete();
                  this.execSessions.remove(sessionId);
               });
               localTerminalRef[0] = localTerminal;
               this.execSessions.put(sessionId, new DockerServiceImpl.ExecSession(sessionId, localTerminal, null, hostId));
               Runnable localCleanup = () -> this.closeExecSession(sessionId);
               emitter.onCompletion(localCleanup);
               emitter.onTimeout(localCleanup);
               emitter.onError(ex -> localCleanup.run());
               this.sendEvent(emitter, "session", sessionId);
               return;
            }

            this.ensurePosix(hostId);
            Handle handle = this.openSsh(host);
            handleRef[0] = handle;
            String shell = this.isBlank(command) ? "/bin/sh" : command.trim();
            String execCmd = "docker exec -it " + this.shellSafe(id) + " " + shell;
            TerminalOperation terminal = handle.client().terminal().width(120).height(30).onOutput(data -> {
               if (!this.sendEvent(emitter, "output", data)) {
                  TerminalOperation t = terminalRef[0];
                  if (t != null) {
                     t.close();
                  }
               }
            }).onClose(() -> {
               this.sendEvent(emitter, "closed", "Session closed");
               emitter.complete();
               if (handleRef[0] != null) {
                  handleRef[0].close();
               }

               this.execSessions.remove(sessionId);
            }).connect();
            terminalRef[0] = terminal;
            DockerTerminal dockerTerminal = new SshDockerTerminal(terminal);
            dockerTerminal.send(execCmd);
            this.execSessions.put(sessionId, new DockerServiceImpl.ExecSession(sessionId, dockerTerminal, handle, hostId));
            Runnable cleanup = () -> this.closeExecSession(sessionId);
            emitter.onCompletion(cleanup);
            emitter.onTimeout(cleanup);
            emitter.onError(ex -> cleanup.run());
            this.sendEvent(emitter, "session", sessionId);
         } catch (Exception var15) {
            log.warn("[docker] 进入容器失败 hostId={} {}: {}", new Object[]{hostId, id, var15.getMessage()});
            this.sendEvent(emitter, "error", "进入容器失败: " + var15.getMessage());
            emitter.complete();
            if (handleRef[0] != null) {
               handleRef[0].close();
            }
         }
      }));
      return emitter;
   }

   @Override
   public ReturnResult<Void> execInput(Long hostId, String id, String sessionId, String input) {
      DockerServiceImpl.ExecSession session = this.execSessions.get(sessionId);
      if (session == null) {
         return ReturnResult.error("会话不存在或已关闭: " + sessionId);
      } else {
         try {
            session.terminal.sendRaw(input);
            return ReturnResult.success();
         } catch (Exception var7) {
            return ReturnResult.error("发送输入失败: " + var7.getMessage());
         }
      }
   }

   @Override
   public ReturnResult<Void> execClose(Long hostId, String id, String sessionId) {
      if (this.execSessions.get(sessionId) == null) {
         return ReturnResult.error("会话不存在或已关闭: " + sessionId);
      } else {
         this.closeExecSession(sessionId);
         return ReturnResult.success();
      }
   }

   private void closeExecSession(String sessionId) {
      DockerServiceImpl.ExecSession session = this.execSessions.remove(sessionId);
      if (session != null) {
         try {
            session.terminal.close();
         } catch (Exception var4) {
            log.debug("[docker] 关闭终端异常: {}", var4.getMessage());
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
         } else {
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker images --format '{{json .}}'");
            if (result.exitCode() != 0) {
               return this.dockerFail(result);
            } else {
               List<Map<String, Object>> list = new ArrayList<>();

               for (String line : this.splitLines(result.stdout())) {
                  JsonNode node = this.objectMapper.readTree(line);
                  Map<String, Object> item = new LinkedHashMap<>();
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
         }
      } catch (UnsupportedOperationException var10) {
         return ReturnResult.error(var10.getMessage());
      } catch (Exception var11) {
         log.warn("[docker] 镜像列表失败 hostId={}: {}", hostId, var11.getMessage());
         return ReturnResult.error("读取镜像列表失败: " + var11.getMessage());
      }
   }

   @Override
   public SseEmitter pullImage(Long hostId, String image, String registryId) {
      SseEmitter emitter = new SseEmitter(1800000L);
      CompletableFuture.runAsync(
         MdcWrap.wrap(
            () -> {
               Handle[] handleRef = new Handle[1];

               try {
                  if (this.isBlank(image) || !image.trim().matches("[A-Za-z0-9][A-Za-z0-9._/:@-]*")) {
                     this.sendEvent(emitter, "error", "镜像名不合法: " + image);
                     emitter.complete();
                     return;
                  }

                  String pullRef = this.registryService.pullRef(registryId, image.trim());
                  DockerHostContext host = this.requireHost(hostId);
                  if (!DockerChannel.isApiMode(host)) {
                     this.ensurePosix(hostId);
                     Handle handle = this.openSsh(host);
                     handleRef[0] = handle;
                     if (!this.loginRegistry(handle, emitter, registryId)) {
                        emitter.complete();
                        return;
                     }

                     this.sendEvent(emitter, "step", "拉取 " + pullRef);
                     int code = handle.client()
                        .exec()
                        .command("docker pull " + this.shQuote(pullRef) + " 2>&1")
                        .stream(line -> this.sendEvent(emitter, "log", line))
                        .exitCode();
                     if (code == 0) {
                        this.sendEvent(emitter, "done", pullRef);
                     } else {
                        this.sendEvent(emitter, "error", "拉取失败（退出码 " + code + "）");
                     }

                     emitter.complete();
                     return;
                  }

                  try {
                     if (this.pullImageViaApi(DockerChannel.client(host), emitter, pullRef, registryId)) {
                        this.sendEvent(emitter, "done", pullRef);
                     }
                  } catch (Exception var16) {
                     log.warn("[docker] 拉取镜像失败 hostId={} {}: {}", new Object[]{hostId, image, var16.getMessage()});
                     this.sendEvent(emitter, "error", "拉取失败: " + var16.getMessage());
                  }

                  emitter.complete();
               } catch (IllegalStateException | IllegalArgumentException var17) {
                  this.sendEvent(emitter, "error", var17.getMessage());
                  emitter.complete();
                  return;
               } catch (UnsupportedOperationException var18) {
                  this.sendEvent(emitter, "error", var18.getMessage());
                  emitter.complete();
                  return;
               } catch (Exception var19) {
                  log.warn("[docker] 拉取镜像失败 hostId={} {}: {}", new Object[]{hostId, image, var19.getMessage()});
                  this.sendEvent(emitter, "error", "拉取镜像失败: " + var19.getMessage());
                  emitter.complete();
                  return;
               } finally {
                  if (handleRef[0] != null) {
                     handleRef[0].close();
                  }
               }
            }
         )
      );
      return emitter;
   }

   @Override
   public ReturnResult<Boolean> removeImage(Long hostId, String imageId, Boolean force) {
      try {
         if (this.isBlank(imageId)) {
            return ReturnResult.error("镜像标识不能为空");
         } else {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
               DockerChannel.client(host).removeImage(imageId.trim(), Boolean.TRUE.equals(force));
               return ReturnResult.ok(true);
            } else {
               this.ensurePosix(hostId);
               String flag = Boolean.TRUE.equals(force) ? " -f" : "";
               DockerExecResult result = this.execRemote(hostId, "docker rmi" + flag + " " + this.shQuote(imageId.trim()) + " 2>&1");
               return result.exitCode() != 0 ? this.dockerFail(result) : ReturnResult.ok(true);
            }
         }
      } catch (UnsupportedOperationException var7) {
         return ReturnResult.error(var7.getMessage());
      } catch (Exception var8) {
         log.warn("[docker] 删除镜像失败 hostId={} {}: {}", new Object[]{hostId, imageId, var8.getMessage()});
         return ReturnResult.error("删除镜像失败: " + var8.getMessage());
      }
   }

   @Override
   public SseEmitter removeImageStream(Long hostId, String imageId, Boolean force) {
      SseEmitter emitter = new SseEmitter(1800000L);
      CompletableFuture.runAsync(MdcWrap.wrap(() -> {
         if (this.isBlank(imageId)) {
            this.sendEvent(emitter, "error", "镜像标识不能为空");
            emitter.complete();
         } else {
            try {
               DockerHostContext host = this.requireHost(hostId);
               if (DockerChannel.isApiMode(host)) {
                  this.sendEvent(emitter, "step", "卸载镜像 " + imageId);
                  DockerChannel.client(host).removeImage(imageId.trim(), Boolean.TRUE.equals(force));
                  this.sendEvent(emitter, "done", imageId);
                  emitter.complete();
                  return;
               }
            } catch (Exception var6) {
               log.warn("[docker] 删除镜像失败 hostId={} {}: {}", new Object[]{hostId, imageId, var6.getMessage()});
               this.sendEvent(emitter, "error", "删除镜像失败: " + var6.getMessage());
               emitter.complete();
               return;
            }

            String flag = Boolean.TRUE.equals(force) ? " -f" : "";
            this.execStream(hostId, emitter, "卸载镜像 " + imageId, "docker rmi" + flag + " " + this.shQuote(imageId.trim()) + " 2>&1", imageId);
         }
      }));
      return emitter;
   }

   @Override
   public ReturnResult<List<Map<String, Object>>> networks(Long hostId) {
      try {
         DockerHostContext host = this.requireHost(hostId);
         if (DockerChannel.isApiMode(host)) {
            return ReturnResult.ok(this.apiNetworks(DockerChannel.client(host).listNetworksRaw()));
         } else {
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker network ls --format '{{json .}}'");
            if (result.exitCode() != 0) {
               return this.dockerFail(result);
            } else {
               List<Map<String, Object>> list = new ArrayList<>();

               for (String line : this.splitLines(result.stdout())) {
                  JsonNode node = this.objectMapper.readTree(line);
                  Map<String, Object> item = new LinkedHashMap<>();
                  item.put("id", node.path("ID").asText(""));
                  item.put("name", node.path("Name").asText(""));
                  item.put("driver", node.path("Driver").asText(""));
                  item.put("scope", node.path("Scope").asText(""));
                  list.add(item);
               }

               return ReturnResult.ok(list);
            }
         }
      } catch (UnsupportedOperationException var9) {
         return ReturnResult.error(var9.getMessage());
      } catch (Exception var10) {
         log.warn("[docker] 网络列表失败 hostId={}: {}", hostId, var10.getMessage());
         return ReturnResult.error("读取网络列表失败: " + var10.getMessage());
      }
   }

   @Override
   public ReturnResult<List<Map<String, Object>>> volumes(Long hostId) {
      try {
         DockerHostContext host = this.requireHost(hostId);
         if (DockerChannel.isApiMode(host)) {
            return ReturnResult.ok(this.apiVolumes(DockerChannel.client(host).listVolumesRaw()));
         } else {
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker volume ls --format '{{json .}}'");
            if (result.exitCode() != 0) {
               return this.dockerFail(result);
            } else {
               List<Map<String, Object>> list = new ArrayList<>();

               for (String line : this.splitLines(result.stdout())) {
                  JsonNode node = this.objectMapper.readTree(line);
                  Map<String, Object> item = new LinkedHashMap<>();
                  item.put("name", node.path("Name").asText(""));
                  item.put("driver", node.path("Driver").asText(""));
                  item.put("mountpoint", node.path("Mountpoint").asText(""));
                  list.add(item);
               }

               return ReturnResult.ok(list);
            }
         }
      } catch (UnsupportedOperationException var9) {
         return ReturnResult.error(var9.getMessage());
      } catch (Exception var10) {
         log.warn("[docker] 卷列表失败 hostId={}: {}", hostId, var10.getMessage());
         return ReturnResult.error("读取卷列表失败: " + var10.getMessage());
      }
   }

   @Override
   public ReturnResult<Map<String, Object>> prune(Long hostId) {
      try {
         DockerHostContext host = this.requireHost(hostId);
         if (DockerChannel.isApiMode(host)) {
            return ReturnResult.ok(DockerChannel.client(host).prune());
         } else {
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker system prune -af --volumes 2>&1");
            if (result.exitCode() != 0) {
               return this.dockerFail(result);
            } else {
               Map<String, Object> out = new LinkedHashMap<>();
               out.put("output", this.truncate(result.stdout()));
               return ReturnResult.ok(out);
            }
         }
      } catch (UnsupportedOperationException var5) {
         return ReturnResult.error(var5.getMessage());
      } catch (Exception var6) {
         log.warn("[docker] 清理失败 hostId={}: {}", hostId, var6.getMessage());
         return ReturnResult.error("清理失败: " + var6.getMessage());
      }
   }

   @Override
   public ReturnResult<Map<String, Object>> createNetwork(Long hostId, DockerNetworkRequest request) {
      try {
         String name = request != null && !this.isBlank(request.getName()) ? request.getName().trim() : "";
         if (this.isBlank(name)) {
            return ReturnResult.error("请填写网络名称");
         } else if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
            return ReturnResult.error("网络名只允许字母、数字、下划线、点与连字符: " + name);
         } else {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
               String driver = request.getDriver() == null ? "" : request.getDriver().trim();
               Map<String, Object> spec = new LinkedHashMap<>();
               spec.put("Name", name);
               spec.put("Driver", driver.isEmpty() ? "bridge" : driver);
               Map<String, Object> options = this.optionMap(request.getOptions());
               if (!options.isEmpty()) {
                  spec.put("Options", options);
               }

               DockerChannel.client(host).createNetwork(spec);
               return this.apiNetworkInspect(DockerChannel.client(host), name);
            } else {
               this.ensurePosix(hostId);
               StringBuilder cmd = new StringBuilder("docker network create --driver bridge ").append(this.shQuote(name));
               String driver = request.getDriver() == null ? "" : request.getDriver().trim();
               if (!driver.isEmpty()) {
                  cmd.append(" --driver ").append(driver);
               }

               if (request.getOptions() != null) {
                  for (String option : request.getOptions()) {
                     cmd.append(" --opt ").append(this.shQuote(option));
                  }
               }

               DockerExecResult result = this.execRemote(hostId, cmd.toString());
               return result.exitCode() != 0 ? this.dockerFail(result) : this.parseNetworkInspect(hostId, name);
            }
         }
      } catch (UnsupportedOperationException var9) {
         return ReturnResult.error(var9.getMessage());
      } catch (Exception var10) {
         log.warn("[docker] 创建网络失败 hostId={}: {}", hostId, var10.getMessage());
         return ReturnResult.error("创建网络失败: " + var10.getMessage());
      }
   }

   @Override
   public ReturnResult<Boolean> removeNetwork(Long hostId, String id) {
      try {
         DockerHostContext host = this.requireHost(hostId);
         if (DockerChannel.isApiMode(host)) {
            DockerChannel.client(host).removeNetwork(id);
            return ReturnResult.ok(true);
         } else {
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker network rm " + this.shellSafe(id));
            return result.exitCode() == 0 ? ReturnResult.ok(true) : this.dockerFail(result);
         }
      } catch (UnsupportedOperationException var5) {
         return ReturnResult.error(var5.getMessage());
      } catch (Exception var6) {
         log.warn("[docker] 删除网络失败 hostId={}: {}", hostId, var6.getMessage());
         return ReturnResult.error("删除网络失败: " + var6.getMessage());
      }
   }

   @Override
   public ReturnResult<Map<String, Object>> createVolume(Long hostId, DockerVolumeRequest request) {
      try {
         String name = request != null && !this.isBlank(request.getName()) ? request.getName().trim() : "";
         if (this.isBlank(name)) {
            return ReturnResult.error("请填写卷名称");
         } else if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
            return ReturnResult.error("卷名只允许字母、数字、下划线、点与连字符: " + name);
         } else {
            DockerHostContext host = this.requireHost(hostId);
            if (DockerChannel.isApiMode(host)) {
               String driver = request.getDriver() == null ? "" : request.getDriver().trim();
               Map<String, Object> spec = new LinkedHashMap<>();
               spec.put("Name", name);
               spec.put("Driver", driver.isEmpty() ? "local" : driver);
               Map<String, Object> options = new LinkedHashMap<>();
               Map<String, Object> labels = new LinkedHashMap<>();
               this.splitVolumeOptions(request.getOptions(), options, labels);
               if (!options.isEmpty()) {
                  spec.put("Options", options);
               }

               if (!labels.isEmpty()) {
                  spec.put("Labels", labels);
               }

               DockerChannel.client(host).createVolume(spec);
               return this.apiVolumeInspect(DockerChannel.client(host), name);
            } else {
               this.ensurePosix(hostId);
               StringBuilder cmd = new StringBuilder("docker volume create --driver local --name ").append(this.shQuote(name));
               String driverx = request.getDriver() == null ? "" : request.getDriver().trim();
               if (!driverx.isEmpty()) {
                  cmd.append(" --driver ").append(driverx);
               }

               if (request.getOptions() != null) {
                  for (String option : request.getOptions()) {
                     if (this.isVolumeLabelOption(option)) {
                        cmd.append(" --label ").append(this.shQuote(option));
                     } else {
                        cmd.append(" --opt ").append(this.shQuote(option));
                     }
                  }
               }

               DockerExecResult result = this.execRemote(hostId, cmd.toString());
               return result.exitCode() != 0 ? this.dockerFail(result) : this.parseVolumeInspect(hostId, name);
            }
         }
      } catch (UnsupportedOperationException var9) {
         return ReturnResult.error(var9.getMessage());
      } catch (Exception var10) {
         log.warn("[docker] 创建卷失败 hostId={}: {}", hostId, var10.getMessage());
         return ReturnResult.error("创建卷失败: " + var10.getMessage());
      }
   }

   @Override
   public ReturnResult<Boolean> removeVolume(Long hostId, String name) {
      try {
         DockerHostContext host = this.requireHost(hostId);
         if (DockerChannel.isApiMode(host)) {
            DockerChannel.client(host).removeVolume(name);
            return ReturnResult.ok(true);
         } else {
            this.ensurePosix(hostId);
            DockerExecResult result = this.execRemote(hostId, "docker volume rm " + this.shellSafe(name));
            return result.exitCode() == 0 ? ReturnResult.ok(true) : this.dockerFail(result);
         }
      } catch (UnsupportedOperationException var5) {
         return ReturnResult.error(var5.getMessage());
      } catch (Exception var6) {
         log.warn("[docker] 删除卷失败 hostId={}: {}", hostId, var6.getMessage());
         return ReturnResult.error("删除卷失败: " + var6.getMessage());
      }
   }

   private List<Map<String, Object>> apiContainers(JsonNode root) {
      List<Map<String, Object>> list = new ArrayList<>();
      if (root != null && root.isArray()) {
         for (JsonNode node : root) {
            Map<String, Object> item = new LinkedHashMap<>();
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
            item.put("network", String.join(",", this.fieldNames(node.path("NetworkSettings").path("Networks"))));
            long created = node.path("Created").asLong(0L);
            item.put("runningFor", this.relativeTime(created));
            item.put("createdAt", this.epochToIso(created));
            list.add(item);
         }

         return list;
      } else {
         return list;
      }
   }

   private List<Map<String, Object>> apiImages(JsonNode root) {
      List<Map<String, Object>> list = new ArrayList<>();
      if (root != null && root.isArray()) {
         for (JsonNode node : root) {
            Map<String, Object> item = new LinkedHashMap<>();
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
      } else {
         return list;
      }
   }

   private List<Map<String, Object>> apiNetworks(JsonNode root) {
      List<Map<String, Object>> list = new ArrayList<>();
      if (root != null && root.isArray()) {
         for (JsonNode node : root) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", node.path("Id").asText(""));
            item.put("name", node.path("Name").asText(""));
            item.put("driver", node.path("Driver").asText(""));
            item.put("scope", node.path("Scope").asText(""));
            list.add(item);
         }

         return list;
      } else {
         return list;
      }
   }

   private List<Map<String, Object>> apiVolumes(JsonNode root) {
      List<Map<String, Object>> list = new ArrayList<>();
      if (root != null && root.isObject()) {
         for (JsonNode node : root.path("Volumes")) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", node.path("Name").asText(""));
            item.put("driver", node.path("Driver").asText(""));
            item.put("mountpoint", node.path("Mountpoint").asText(""));
            list.add(item);
         }

         return list;
      } else {
         return list;
      }
   }

   private ReturnResult<Map<String, Object>> apiNetworkInspect(DockerEngineClient client, String name) throws IOException, InterruptedException {
      JsonNode node = client.inspectNetworkRaw(name);
      if (node != null && node.isObject()) {
         Map<String, Object> out = new LinkedHashMap<>();
         out.put("id", node.path("Id").asText(""));
         out.put("name", node.path("Name").asText(""));
         out.put("driver", node.path("Driver").asText(""));
         out.put("scope", node.path("Scope").asText(""));
         out.put("labels", this.toLabelMap(node.path("Labels")));
         return ReturnResult.ok(out);
      } else {
         return ReturnResult.error("网络创建结果无法解析");
      }
   }

   private ReturnResult<Map<String, Object>> apiVolumeInspect(DockerEngineClient client, String name) throws IOException, InterruptedException {
      JsonNode node = client.inspectVolumeRaw(name);
      if (node != null && node.isObject()) {
         Map<String, Object> out = new LinkedHashMap<>();
         out.put("name", node.path("Name").asText(""));
         out.put("driver", node.path("Driver").asText(""));
         out.put("mountpoint", node.path("Mountpoint").asText(""));
         out.put("labels", this.toLabelMap(node.path("Labels")));
         return ReturnResult.ok(out);
      } else {
         return ReturnResult.error("卷创建结果无法解析");
      }
   }

   private void runContainerViaApi(DockerEngineClient client, SseEmitter emitter, DockerCreateRequest request, String pullRef) {
      try {
         if (!Boolean.FALSE.equals(request.getPull())) {
            this.sendEvent(emitter, "step", "拉取镜像 " + pullRef);
            if (!this.pullImageViaApi(client, emitter, pullRef, request.getRegistryId())) {
               emitter.complete();
               return;
            }
         }

         this.sendEvent(emitter, "step", "创建并启动容器");
         String containerId = client.createContainer(this.safe(request.getName()).trim(), this.buildRunSpec(request, pullRef));
         client.startContainer(containerId);
         this.sendEvent(emitter, "done", containerId);
      } catch (Exception var6) {
         log.warn("[docker] 创建容器失败(API): {}", var6.getMessage());
         this.sendEvent(emitter, "error", "创建容器失败: " + var6.getMessage());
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

      try (InputStream stream = client.pullImageStream(fromImage, tag, this.registryAuthHeader(registryId))) {
         BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));

         String line;
         while ((line = reader.readLine()) != null) {
            if (!line.isBlank()) {
               JsonNode node;
               try {
                  node = this.objectMapper.readTree(line);
               } catch (Exception var16) {
                  continue;
               }

               JsonNode errorDetail = node.path("errorDetail");
               if (errorDetail.isObject() && !errorDetail.path("message").asText("").isEmpty()) {
                  this.sendEvent(emitter, "error", "拉取失败: " + errorDetail.path("message").asText(""));
                  return false;
               }

               if (!node.path("error").asText("").isEmpty()) {
                  this.sendEvent(emitter, "error", "拉取失败: " + node.path("error").asText(""));
                  return false;
               }

               String status = node.path("status").asText("");
               String progress = node.path("progress").asText("");
               String text = status.isEmpty() ? progress : (progress.isEmpty() ? status : status + " " + progress);
               if (!text.isBlank()) {
                  this.sendEvent(emitter, "log", text);
               }
            }
         }
      }

      return true;
   }

   private String registryAuthHeader(String registryId) {
      if (this.isBlank(registryId)) {
         return null;
      } else {
         try {
            RegistryConfig config = this.registryService.config(registryId);
            if (!this.isBlank(config.getUsername()) && !this.isBlank(config.getPassword())) {
               Map<String, Object> auth = new LinkedHashMap<>();
               auth.put("username", config.getUsername().trim());
               auth.put("password", config.getPassword());
               auth.put("serveraddress", this.registryService.loginHost(config));
               return Base64.getEncoder().encodeToString(this.objectMapper.writeValueAsBytes(auth));
            } else {
               return null;
            }
         } catch (Exception var4) {
            log.warn("[docker] 组装镜像库凭据失败 id={}: {}", registryId, var4.getMessage());
            return null;
         }
      }
   }

   private Map<String, Object> buildRunSpec(DockerCreateRequest request, String image) {
      Map<String, Object> spec = new LinkedHashMap<>();
      spec.put("Image", image);
      if (!this.isBlank(request.getCommand())) {
         List<String> cmd = new ArrayList<>();

         for (String part : request.getCommand().trim().split("\\s+")) {
            cmd.add(part);
         }

         spec.put("Cmd", cmd);
      }

      if (request.getEnv() != null) {
         List<String> env = new ArrayList<>();

         for (String item : request.getEnv()) {
            if (!this.isBlank(item)) {
               env.add(item.trim());
            }
         }

         if (!env.isEmpty()) {
            spec.put("Env", env);
         }
      }

      Map<String, Object> hostConfig = new LinkedHashMap<>();
      if (request.getVolumes() != null) {
         List<String> binds = new ArrayList<>();

         for (String itemx : request.getVolumes()) {
            if (!this.isBlank(itemx)) {
               binds.add(itemx.trim());
            }
         }

         if (!binds.isEmpty()) {
            hostConfig.put("Binds", binds);
         }
      }

      if (!this.isBlank(request.getNetwork())) {
         hostConfig.put("NetworkMode", request.getNetwork().trim());
      }

      if (!this.isBlank(request.getRestartPolicy())) {
         Map<String, Object> restartPolicy = new LinkedHashMap<>();
         restartPolicy.put("Name", request.getRestartPolicy().trim());
         hostConfig.put("RestartPolicy", restartPolicy);
      }

      if (request.getPorts() != null) {
         Map<String, Object> exposed = new LinkedHashMap<>();
         Map<String, Object> bindings = new LinkedHashMap<>();

         for (String itemxx : request.getPorts()) {
            if (!this.isBlank(itemxx)) {
               String value = itemxx.trim();
               String proto = "tcp";
               int slash = value.indexOf(47);
               if (slash > 0) {
                  proto = value.substring(slash + 1);
                  value = value.substring(0, slash);
               }

               String[] pair = value.split(":");
               if (pair.length == 2) {
                  String key = pair[1] + "/" + proto;
                  exposed.put(key, new LinkedHashMap());
                  Map<String, Object> binding = new LinkedHashMap<>();
                  binding.put("HostIp", "");
                  binding.put("HostPort", pair[0]);
                  List<Map<String, Object>> list = new ArrayList<>();
                  list.add(binding);
                  bindings.put(key, list);
               }
            }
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
      Map<String, Object> out = new LinkedHashMap<>();
      if (options == null) {
         return out;
      } else {
         for (String option : options) {
            if (!this.isBlank(option)) {
               int idx = option.indexOf(61);
               if (idx > 0) {
                  out.put(option.substring(0, idx).trim(), option.substring(idx + 1).trim());
               }
            }
         }

         return out;
      }
   }

   private boolean isVolumeLabelOption(String option) {
      if (this.isBlank(option)) {
         return false;
      } else {
         int idx = option.indexOf(61);
         return idx > 0 && "label".equalsIgnoreCase(option.substring(0, idx).trim());
      }
   }

   private void splitVolumeOptions(List<String> options, Map<String, Object> optionsOut, Map<String, Object> labelsOut) {
      if (options != null) {
         for (String option : options) {
            if (!this.isBlank(option)) {
               int idx = option.indexOf(61);
               if (idx > 0) {
                  String key = option.substring(0, idx).trim();
                  String value = option.substring(idx + 1).trim();
                  if ("label".equalsIgnoreCase(key)) {
                     labelsOut.put(key, value);
                  } else {
                     optionsOut.put(key, value);
                  }
               }
            }
         }
      }
   }

   private String apiPortSummary(JsonNode ports) {
      if (ports != null && ports.isArray() && !ports.isEmpty()) {
         List<String> parts = new ArrayList<>();

         for (JsonNode port : ports) {
            String ip = port.path("IP").asText("");
            long publicPort = port.path("PublicPort").asLong(0L);
            long privatePort = port.path("PrivatePort").asLong(0L);
            String type = port.path("Type").asText("tcp");
            if (publicPort > 0L) {
               parts.add(ip + ":" + publicPort + "->" + privatePort + "/" + type);
            } else {
               parts.add(privatePort + "/" + type);
            }
         }

         return String.join(", ", parts);
      } else {
         return "";
      }
   }

   private List<String> fieldNames(JsonNode objectNode) {
      List<String> names = new ArrayList<>();
      if (objectNode != null && objectNode.isObject()) {
         objectNode.fields().forEachRemaining(entry -> names.add((String)entry.getKey()));
      }

      return names;
   }

   private String relativeTime(long epochSeconds) {
      if (epochSeconds <= 0L) {
         return "";
      } else {
         long seconds = Math.max(0L, Instant.now().getEpochSecond() - epochSeconds);
         if (seconds < 60L) {
            return seconds + (seconds == 1L ? " second ago" : " seconds ago");
         } else {
            long minutes = seconds / 60L;
            if (minutes < 60L) {
               return minutes + (minutes == 1L ? " minute ago" : " minutes ago");
            } else {
               long hours = minutes / 60L;
               if (hours < 24L) {
                  return hours + (hours == 1L ? " hour ago" : " hours ago");
               } else {
                  long days = hours / 24L;
                  return days + (days == 1L ? " day ago" : " days ago");
               }
            }
         }
      }
   }

   private String epochToIso(long epochSeconds) {
      return epochSeconds <= 0L ? "" : API_ISO_FORMAT.format(Instant.ofEpochSecond(epochSeconds));
   }

   private String humanSize(long bytes) {
      if (bytes <= 0L) {
         return "0B";
      } else {
         String[] units = new String[]{"B", "kB", "MB", "GB", "TB", "PB"};
         double value = (double)bytes;

         int unit;
         for (unit = 0; value >= 1000.0 && unit < units.length - 1; unit++) {
            value /= 1000.0;
         }

         return unit == 0 ? (long)value + units[0] : String.format(Locale.ROOT, "%.1f%s", value, units[unit]);
      }
   }

   private JsonNode parseSingleObject(String stdout, String what) throws Exception {
      JsonNode node = this.objectMapper.readTree(stdout);
      if (node.isArray() && node.size() > 0) {
         return node.get(0);
      } else {
         return (JsonNode)(node.isObject() ? node : MissingNode.getInstance());
      }
   }

   private ReturnResult<Map<String, Object>> parseNetworkInspect(Long hostId, String name) throws Exception {
      DockerExecResult result = this.execRemote(hostId, "docker network inspect " + this.shQuote(name) + " --format '{{json .}}'");
      if (result.exitCode() != 0) {
         return ReturnResult.error("查询网络创建结果失败: " + this.truncate(result.stdout() + result.stderr()));
      } else {
         JsonNode node = this.parseSingleObject(result.stdout(), "网络");
         if (node.isMissingNode()) {
            return ReturnResult.error("网络创建结果无法解析");
         } else {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", node.path("Id").asText(""));
            out.put("name", node.path("Name").asText(""));
            out.put("driver", node.path("Driver").asText(""));
            out.put("scope", node.path("Scope").asText(""));
            out.put("labels", this.toLabelMap(node.path("Labels")));
            return ReturnResult.ok(out);
         }
      }
   }

   private ReturnResult<Map<String, Object>> parseVolumeInspect(Long hostId, String name) throws Exception {
      DockerExecResult result = this.execRemote(hostId, "docker volume inspect " + this.shQuote(name) + " --format '{{json .}}'");
      if (result.exitCode() != 0) {
         return ReturnResult.error("查询卷创建结果失败: " + this.truncate(result.stdout() + result.stderr()));
      } else {
         JsonNode node = this.parseSingleObject(result.stdout(), "卷");
         if (node.isMissingNode()) {
            return ReturnResult.error("卷创建结果无法解析");
         } else {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("name", node.path("Name").asText(""));
            out.put("driver", node.path("Driver").asText(""));
            out.put("mountpoint", node.path("Mountpoint").asText(""));
            out.put("labels", this.toLabelMap(node.path("Labels")));
            return ReturnResult.ok(out);
         }
      }
   }

   private Map<String, Object> toLabelMap(JsonNode node) {
      Map<String, Object> out = new LinkedHashMap<>();
      if (node != null && node.isObject()) {
         node.fields().forEachRemaining(e -> out.put((String)e.getKey(), ((JsonNode)e.getValue()).asText("")));
         return out;
      } else {
         return out;
      }
   }

   private boolean loginRegistry(Handle handle, SseEmitter emitter, String registryId) {
      if (this.isBlank(registryId)) {
         return true;
      } else {
         RegistryConfig config = this.registryService.config(registryId);
         if (!this.isBlank(config.getUsername()) && !this.isBlank(config.getPassword())) {
            String host = this.registryService.loginHost(config);
            this.sendEvent(emitter, "step", "登录镜像库 " + this.safe(config.getName()));

            try {
               int code = handle.client()
                  .exec()
                  .command(this.buildLoginCommand(config, host) + " 2>&1")
                  .stream(line -> this.sendEvent(emitter, "log", line))
                  .exitCode();
               if (code != 0) {
                  this.sendEvent(emitter, "error", "登录镜像库失败（退出码 " + code + "）: " + host);
                  return false;
               } else {
                  return true;
               }
            } catch (Exception var7) {
               log.warn("[docker] 登录镜像库失败 id={}: {}", registryId, var7.getMessage());
               this.sendEvent(emitter, "error", "登录镜像库失败: " + var7.getMessage());
               return false;
            }
         } else {
            return true;
         }
      }
   }

   private String buildLoginCommand(RegistryConfig config, String host) {
      String password = this.safe(config.getPassword()).replace("\r", "").replace("\n", "");
      return "docker login -u "
         + this.shQuote(config.getUsername().trim())
         + " --password-stdin "
         + this.shQuote(host)
         + " <<'CHUA_DOCKER_LOGIN_EOF'\n"
         + password
         + "\nCHUA_DOCKER_LOGIN_EOF";
   }

   private void execStream(Long hostId, SseEmitter emitter, String step, String command, String done) {
      Handle[] handleRef = new Handle[1];

      try {
         DockerHostContext host = this.requireHost(hostId);
         if (!this.isLocalHost(host)) {
            this.ensurePosix(hostId);
            Handle handle = this.openSsh(host);
            handleRef[0] = handle;
            this.sendEvent(emitter, "step", step);
            String[] lastLine = new String[1];
            int code = handle.client().exec().command(command).stream(line -> {
               lastLine[0] = line;
               this.sendEvent(emitter, "log", line);
            }).exitCode();
            if (code == 0) {
               this.sendEvent(emitter, "done", done);
            } else {
               this.sendEvent(emitter, "error", "执行失败（退出码 " + code + "）: " + this.safe(lastLine[0]));
            }

            emitter.complete();
            return;
         }

         this.execStreamLocal(hostId, emitter, step, command, done);
      } catch (UnsupportedOperationException var15) {
         this.sendEvent(emitter, "error", var15.getMessage());
         emitter.complete();
         return;
      } catch (Exception var16) {
         log.warn("[docker] 流式命令失败 hostId={} {}: {}", new Object[]{hostId, step, var16.getMessage()});
         this.sendEvent(emitter, "error", "执行失败: " + var16.getMessage());
         emitter.complete();
         return;
      } finally {
         if (handleRef[0] != null) {
            handleRef[0].close();
         }
      }
   }

   private void execStreamLocal(Long hostId, SseEmitter emitter, String step, String command, String done) {
      LocalDockerExecutor.FollowHandle[] followRef = new LocalDockerExecutor.FollowHandle[1];

      try {
         this.sendEvent(emitter, "step", step);
         String[] lastLine = new String[1];
         LocalDockerExecutor.FollowHandle follow = this.localExecutor.follow(command, line -> {
            lastLine[0] = line;
            this.sendEvent(emitter, "log", line);
         });
         followRef[0] = follow;
         Integer code = this.awaitFollow(follow, 300);
         if (code == null) {
            this.sendEvent(emitter, "error", "执行超时（300s）: " + step);
         } else if (code == 0) {
            this.sendEvent(emitter, "done", done);
         } else {
            this.sendEvent(emitter, "error", "执行失败（退出码 " + code + "）: " + this.safe(lastLine[0]));
         }

         emitter.complete();
      } catch (Exception var13) {
         log.warn("[docker] 流式命令失败 hostId={} {}: {}", new Object[]{hostId, step, var13.getMessage()});
         this.sendEvent(emitter, "error", "执行失败: " + var13.getMessage());
         emitter.complete();
      } finally {
         if (followRef[0] != null) {
            followRef[0].close();
         }
      }
   }

   private Integer awaitFollow(LocalDockerExecutor.FollowHandle follow, int timeoutSeconds) {
      try {
         return CompletableFuture.supplyAsync(follow::await).get((long)timeoutSeconds, TimeUnit.SECONDS);
      } catch (TimeoutException var5) {
         follow.close();
         return null;
      } catch (InterruptedException var6) {
         Thread.currentThread().interrupt();
         follow.close();
         return null;
      } catch (ExecutionException var7) {
         Throwable cause = (Throwable)(var7.getCause() == null ? var7 : var7.getCause());
         throw new IllegalStateException("本机命令等待失败: " + cause.getMessage(), cause);
      }
   }

   private void runContainerLocal(Long hostId, SseEmitter emitter, DockerCreateRequest request, String pullRef, String run) {
      try {
         if (!Boolean.FALSE.equals(request.getPull())) {
            if (!this.loginRegistryLocal(emitter, request.getRegistryId())) {
               emitter.complete();
               return;
            }

            this.sendEvent(emitter, "step", "拉取镜像 " + pullRef);
            String[] pullLast = new String[1];
            LocalDockerExecutor.FollowHandle pull = this.localExecutor.follow("docker pull " + this.shQuote(pullRef) + " 2>&1", line -> {
               pullLast[0] = line;
               this.sendEvent(emitter, "log", line);
            });
            Integer pullCode = this.awaitFollow(pull, 1800);
            if (pullCode == null) {
               this.sendEvent(emitter, "error", "拉取镜像超时（1800s），请确认镜像名与网络");
               emitter.complete();
               return;
            }

            if (pullCode != 0) {
               this.sendEvent(emitter, "error", "拉取镜像失败（退出码 " + pullCode + "），请确认镜像名与网络");
               emitter.complete();
               return;
            }
         }

         this.sendEvent(emitter, "step", "创建并启动容器");
         String[] lastLine = new String[1];
         LocalDockerExecutor.FollowHandle follow = this.localExecutor.follow(run + " 2>&1", line -> {
            lastLine[0] = line;
            this.sendEvent(emitter, "log", line);
         });
         Integer runCode = this.awaitFollow(follow, 300);
         if (runCode == null) {
            this.sendEvent(emitter, "error", "创建容器超时（300s）");
            emitter.complete();
            return;
         }

         if (runCode != 0) {
            this.sendEvent(emitter, "error", "创建容器失败（退出码 " + runCode + "）: " + this.safe(lastLine[0]));
            emitter.complete();
            return;
         }

         this.sendEvent(emitter, "done", this.safe(lastLine[0]).trim());
         emitter.complete();
      } catch (IllegalStateException | IllegalArgumentException var9) {
         this.sendEvent(emitter, "error", var9.getMessage());
         emitter.complete();
      } catch (Exception var10) {
         log.warn("[docker] 本机创建容器失败 hostId={}: {}", hostId, var10.getMessage());
         this.sendEvent(emitter, "error", "创建容器失败: " + var10.getMessage());
         emitter.complete();
      }
   }

   private void streamContainerLogsLocal(Long hostId, SseEmitter emitter, String sessionId, String id, Integer tail) {
      LocalDockerExecutor.FollowHandle[] followRef = new LocalDockerExecutor.FollowHandle[1];

      try {
         int lines = tail != null && tail >= 1 ? tail : 100;
         String cmd = "docker logs -f --tail " + lines + " " + this.shellSafe(id) + " 2>&1";
         LocalDockerExecutor.FollowHandle follow = this.localExecutor.follow(cmd, line -> {
            if (!this.sendEvent(emitter, "log", line) && followRef[0] != null) {
               followRef[0].close();
            }
         });
         followRef[0] = follow;
         Thread watcher = new Thread(follow::await, "docker-local-logs-" + sessionId);
         watcher.setDaemon(true);
         watcher.start();
         Runnable cleanup = follow::close;
         emitter.onCompletion(cleanup);
         emitter.onTimeout(cleanup);
         emitter.onError(ex -> cleanup.run());
         this.sendEvent(emitter, "session", sessionId);
      } catch (Exception var12) {
         log.warn("[docker] 日志流失败 hostId={} {}: {}", new Object[]{hostId, id, var12.getMessage()});
         this.sendEvent(emitter, "error", "日志流启动失败: " + var12.getMessage());
         emitter.complete();
         if (followRef[0] != null) {
            followRef[0].close();
         }
      }
   }

   private boolean loginRegistryLocal(SseEmitter emitter, String registryId) {
      if (this.isBlank(registryId)) {
         return true;
      } else {
         RegistryConfig config = this.registryService.config(registryId);
         if (!this.isBlank(config.getUsername()) && !this.isBlank(config.getPassword())) {
            String host = this.registryService.loginHost(config);
            this.sendEvent(emitter, "step", "登录镜像库 " + this.safe(config.getName()));

            try {
               DockerExecResult result = this.localExecutor
                  .login(config.getUsername().trim(), host, config.getPassword(), line -> this.sendEvent(emitter, "log", line));
               if (result.exitCode() == 0) {
                  return true;
               } else {
                  String detail = result.stderr() != null && !result.stderr().isBlank() ? result.stderr() : result.stdout();
                  String extra = detail != null && !detail.isBlank() ? " — " + this.truncate(detail.trim()) : "";
                  this.sendEvent(emitter, "error", "登录镜像库失败（退出码 " + result.exitCode() + "）: " + host + extra);
                  return false;
               }
            } catch (Exception var8) {
               log.warn("[docker] 登录镜像库失败 id={}: {}", registryId, var8.getMessage());
               this.sendEvent(emitter, "error", "登录镜像库失败: " + var8.getMessage());
               return false;
            }
         } else {
            return true;
         }
      }
   }

   private String buildRunCommand(DockerCreateRequest request, String image) {
      StringBuilder sb = new StringBuilder("docker run -d");
      if (!this.isBlank(request.getName())) {
         String name = request.getName().trim();
         if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
            throw new IllegalArgumentException("容器名只允许字母、数字、下划线、点与连字符: " + name);
         }

         sb.append(" --name ").append(this.shQuote(name));
      }

      if (!this.isBlank(request.getRestartPolicy())) {
         String policy = request.getRestartPolicy().trim();
         if (!List.of("no", "always", "unless-stopped", "on-failure").contains(policy)) {
            throw new IllegalArgumentException("重启策略不合法: " + policy);
         }

         sb.append(" --restart ").append(policy);
      }

      if (!this.isBlank(request.getNetwork())) {
         String network = request.getNetwork().trim();
         if (!network.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
            throw new IllegalArgumentException("网络名不合法: " + network);
         }

         sb.append(" --network ").append(this.shQuote(network));
      }

      if (request.getPorts() != null) {
         for (String port : request.getPorts()) {
            if (!this.isBlank(port)) {
               String value = port.trim();
               if (!value.matches("\\d{1,5}:\\d{1,5}(/(tcp|udp))?")) {
                  throw new IllegalArgumentException("端口映射格式应为 宿主端口:容器端口[/tcp|udp]: " + value);
               }

               sb.append(" -p ").append(value);
            }
         }
      }

      if (request.getEnv() != null) {
         for (String env : request.getEnv()) {
            if (!this.isBlank(env)) {
               String value = env.trim();
               if (!value.matches("[A-Za-z_][A-Za-z0-9_]*=.*")) {
                  throw new IllegalArgumentException("环境变量格式应为 KEY=VALUE: " + value);
               }

               sb.append(" -e ").append(this.shQuote(value));
            }
         }
      }

      if (request.getVolumes() != null) {
         for (String volume : request.getVolumes()) {
            if (!this.isBlank(volume)) {
               String value = volume.trim();
               if (!value.matches("[^:\\s]+:[^:\\s]+")) {
                  throw new IllegalArgumentException("卷映射格式应为 宿主路径:容器路径: " + value);
               }

               sb.append(" -v ").append(this.shQuote(value));
            }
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
      Map<String, Object> out = new LinkedHashMap<>();
      out.put("id", node.path("Id").asText(""));
      out.put("name", this.stripSlash(node.path("Name").asText("")));
      out.put("created", this.toIso(node.path("Created").asText("")));
      out.put("platform", node.path("Platform").asText(""));
      out.put("image", node.path("Config").path("Image").asText(""));
      out.put("imageId", node.path("Image").asText(""));
      out.put("restartCount", node.path("RestartCount").asInt(0));
      out.put("logPath", node.path("LogPath").asText(""));
      JsonNode state = node.path("State");
      Map<String, Object> stateView = new LinkedHashMap<>();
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
      List<Map<String, Object>> ports = new ArrayList<>();
      JsonNode portNode = node.path("NetworkSettings").path("Ports");
      if (portNode.isObject()) {
         portNode.fields().forEachRemaining(entry -> {
            String containerPort = (String)entry.getKey();
            JsonNode bindings = (JsonNode)entry.getValue();
            if (bindings != null && bindings.isArray() && !bindings.isEmpty()) {
               for (JsonNode binding : bindings) {
                  Map<String, Object> itemx = new LinkedHashMap<>();
                  itemx.put("container", containerPort);
                  itemx.put("host", binding.path("HostPort").asText(""));
                  itemx.put("hostIp", binding.path("HostIp").asText(""));
                  ports.add(itemx);
               }
            } else {
               Map<String, Object> itemxx = new LinkedHashMap<>();
               itemxx.put("container", containerPort);
               itemxx.put("host", "");
               itemxx.put("hostIp", "");
               ports.add(itemxx);
            }
         });
      }

      out.put("ports", ports);
      List<Map<String, Object>> mounts = new ArrayList<>();

      for (JsonNode mount : node.path("Mounts")) {
         Map<String, Object> item = new LinkedHashMap<>();
         item.put("type", mount.path("Type").asText(""));
         item.put("source", mount.path("Source").asText(""));
         item.put("destination", mount.path("Destination").asText(""));
         item.put("mode", mount.path("Mode").asText(""));
         item.put("rw", mount.path("RW").asBoolean(true));
         mounts.add(item);
      }

      out.put("mounts", mounts);
      List<Map<String, Object>> networks = new ArrayList<>();
      JsonNode networkNode = node.path("NetworkSettings").path("Networks");
      if (networkNode.isObject()) {
         networkNode.fields().forEachRemaining(entry -> {
            Map<String, Object> itemx = new LinkedHashMap<>();
            itemx.put("name", entry.getKey());
            itemx.put("ip", ((JsonNode)entry.getValue()).path("IPAddress").asText(""));
            itemx.put("gateway", ((JsonNode)entry.getValue()).path("Gateway").asText(""));
            itemx.put("mac", ((JsonNode)entry.getValue()).path("MacAddress").asText(""));
            networks.add(itemx);
         });
      }

      out.put("networks", networks);
      return out;
   }

   private DockerHostContext requireHost(Long hostId) {
      return this.hostContexts.require(hostId);
   }

   private Handle openSsh(DockerHostContext host) throws IOException {
      return SshSessions.open(host.address(), host.port(), host.username(), host.password(), host.privateKey());
   }

   private void ensurePosix(Long hostId) {
      DockerHostContext host = this.requireHost(hostId);
      if (!this.isLocalHost(host)) {
         if (host.isWindows()) {
            throw new UnsupportedOperationException("该主机为 Windows，暂不支持 Docker 管理");
         }
      }
   }

   private boolean isLocalHost(DockerHostContext host) {
      return host != null && host.isLocal();
   }

   private DockerExecResult execRemote(Long hostId, String command) throws Exception {
      DockerHostContext host = this.requireHost(hostId);
      if (host == null) {
         throw new IllegalStateException("主机不存在: " + hostId);
      } else if (this.isLocalHost(host)) {
         return this.localExecutor.exec(command, 30, null);
      } else {
         Handle handle = null;

         DockerExecResult var6;
         try {
            handle = this.openSsh(host);
            ExecResult result = handle.client().exec().command(command).execute();
            var6 = new DockerExecResult(result.exitCode(), result.stdout(), result.stderr());
         } finally {
            if (handle != null) {
               handle.close();
            }
         }

         return var6;
      }
   }

   private <T> ReturnResult<T> dockerFail(DockerExecResult result) {
      String err = result.stderr() != null && !result.stderr().isBlank() ? result.stderr() : result.stdout();
      err = err == null ? "" : err.trim();
      String low = err.toLowerCase();
      return !low.contains("command not found")
            && !low.contains("no such file")
            && !low.contains("not found:dockerd")
            && !low.contains("cannot connect to the docker daemon")
         ? ReturnResult.error("Docker 执行失败: " + (err.isBlank() ? "退出码 " + result.exitCode() : this.truncate(err)))
         : ReturnResult.error("主机未安装或未启动 Docker" + (err.isBlank() ? "" : ": " + this.truncate(err)));
   }

   private String shQuote(String value) {
      return "'" + (value == null ? "" : value.replace("'", "'\\''")) + "'";
   }

   private String shellSafe(String value) {
      return value == null ? "" : value.replaceAll("[^a-zA-Z0-9._:-]", "");
   }

   private boolean sendEvent(SseEmitter emitter, String name, String data) {
      try {
         emitter.send(SseEmitter.event().name(name).data(data == null ? "" : data, MediaType.TEXT_PLAIN));
         return true;
      } catch (IllegalStateException | IOException var5) {
         return false;
      }
   }

   private List<String> toTextList(JsonNode node) {
      List<String> list = new ArrayList<>();
      if (node == null || node.isMissingNode() || node.isNull()) {
         return list;
      } else if (node.isArray()) {
         for (JsonNode item : node) {
            list.add(item.asText(""));
         }

         return list;
      } else if (node.isObject()) {
         node.fields().forEachRemaining(entry -> list.add((String)entry.getKey() + "=" + ((JsonNode)entry.getValue()).asText("")));
         return list;
      } else {
         return list;
      }
   }

   private List<String> splitLines(String stdout) {
      List<String> lines = new ArrayList<>();
      if (stdout == null) {
         return lines;
      } else {
         for (String line : stdout.split("\n")) {
            if (!line.isBlank()) {
               lines.add(line.trim());
            }
         }

         return lines;
      }
   }

   private String firstName(String names) {
      return names != null && !names.isBlank() ? this.stripSlash(names.split(",")[0].trim()) : "";
   }

   private String stripSlash(String name) {
      if (name == null) {
         return "";
      } else {
         return name.startsWith("/") ? name.substring(1) : name;
      }
   }

   private String toIso(String raw) {
      if (raw != null && !raw.isBlank()) {
         String body = raw;
         int dot = raw.indexOf(46);
         if (dot > 0) {
            body = raw.substring(0, dot);
         }

         if (body.length() > 19) {
            body = body.substring(0, 19);
         }

         return body.replace(' ', 'T');
      } else {
         return "";
      }
   }

   private String truncate(String text) {
      if (text == null) {
         return "";
      } else {
         return text.length() > 65536 ? text.substring(0, 65536) + "…" : text;
      }
   }

   private String safe(String value) {
      return value == null ? "" : value;
   }

   private boolean isBlank(String value) {
      return value == null || value.isBlank();
   }

   @Generated
   public DockerServiceImpl(
      final DockerHostContextCache hostContexts,
      final LocalDockerExecutor localExecutor,
      final RegistryService registryService,
      final TemplateService templateService
   ) {
      this.hostContexts = hostContexts;
      this.localExecutor = localExecutor;
      this.registryService = registryService;
      this.templateService = templateService;
   }

   private static final class ExecSession {
      private final String sessionId;
      private final DockerTerminal terminal;
      private final Handle handle;
      private final Long hostId;

      private ExecSession(String sessionId, DockerTerminal terminal, Handle handle, Long hostId) {
         this.sessionId = sessionId;
         this.terminal = terminal;
         this.handle = handle;
         this.hostId = hostId;
      }
   }
}
