package com.chua.starter.server.support.service.impl;

import com.chua.common.support.apm.MethodDiagnosticProvider;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
import com.chua.starter.server.support.entity.MsExecLog;
import com.chua.starter.server.support.entity.MsServerHost;
import com.chua.starter.server.support.entity.MsServerProject;
import com.chua.starter.server.support.entity.MsServerRelease;
import com.chua.starter.server.support.mapper.MsServerHostMapper;
import com.chua.starter.server.support.mapper.MsServerProjectMapper;
import com.chua.starter.server.support.mapper.MsServerReleaseMapper;
import com.chua.starter.server.support.service.ExecService;
import com.chua.starter.server.support.spi.ProjectTypeProviderRegistry;
import com.chua.starter.server.support.util.HostPlatforms;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;

/** 容器托管的 Arthas 方法诊断 SPI；缺少 server 模块时不注册，不主动 attach。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ArthasMethodDiagnosticProvider implements MethodDiagnosticProvider {
    private final ObjectProvider<AuthService> authServices;
    private final MsServerProjectMapper projects;
    private final MsServerReleaseMapper releases;
    private final MsServerHostMapper hosts;
    private final ProjectTypeProviderRegistry projectTypes;
    private final ExecService execService;
    private final ConcurrentMap<Long, ReentrantLock> hostLocks = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return "arthas";
    }

    @Override
    public Result diagnose(Request request) {
        // 权限注解在未装鉴权实现时可能跳过；此处显式拒绝匿名与非管理员。
        AuthService auth = authServices.getIfUnique();
        CurrentUser user = auth == null ? null : auth.getCurrentUser();
        if (user == null || !auth.isAuthenticated() || !user.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "方法诊断仅允许已认证管理员执行");
        }
        validate(request);
        MsServerProject project = projects.selectById(request.projectId());
        if (project == null || !projectTypes.resolveOrGeneric(project.getProjectType()).javaProcess()) {
            return new Result(false, "目标不是可诊断的 JVM 项目", "");
        }
        MsServerRelease release = releases.selectById(project.getReleaseId());
        MsServerHost host = release == null ? null : hosts.selectById(release.getHostId());
        if (host == null || project.getProjectPath() == null || project.getProjectPath().isBlank()) {
            return new Result(false, "项目缺少主机或项目目录，无法核对目标进程", "");
        }
        ReentrantLock lock = hostLocks.computeIfAbsent(host.getId(), ignored -> new ReentrantLock());
        if (!lock.tryLock()) {
            return new Result(false, "目标主机已有方法诊断在执行，请待其结束后重试", "");
        }
        String marker = "LOGGER_DIAG_" + UUID.randomUUID().toString().replace("-", "");
        try {
            String traceCommand = "trace " + request.className() + " " + request.methodName()
                    + " -n " + request.maxSamples() + " --skipJDKMethod true";
            String pidFile = project.getProjectPath().replace('\\', '/') + "/app.pid";
            String command = ArthasTelnetCommand.command(
                    HostPlatforms.WINDOWS.equals(HostPlatforms.normalize(host.getServerHostOsType())),
                    pidFile, request.telnetPort(), traceCommand, request.timeoutSeconds(), marker);
            log.info("[Arthas] 受限诊断开始 projectId={} hostId={} class={} method={} samples={} timeout={}s",
                    request.projectId(), host.getId(), request.className(), request.methodName(),
                    request.maxSamples(), request.timeoutSeconds());
            var response = execService.runCommand(List.of(host.getId()), command, request.timeoutSeconds() + 18, null);
            List<MsExecLog> logs = response.getData();
            if (!response.isOk() || logs == null || logs.isEmpty()) {
                return new Result(false, "远端诊断执行失败；需已挂载 Arthas、Python 3 与有效 app.pid", "");
            }
            MsExecLog execution = logs.getFirst();
            String output = execution.getServerExecLogOutput();
            output = output == null ? "" : output;
            boolean completed = output.lines().anyMatch((marker + " COMPLETED")::equals)
                    && Integer.valueOf(0).equals(execution.getServerExecLogExitCode());
            boolean interrupted = output.lines().anyMatch((marker + " INTERRUPTED")::equals);
            String message = completed ? "命令已正常结束；是否命中调用请检查输出"
                    : interrupted ? "达到时间或输出上限，已发送中断并收到终端提示符"
                    : "诊断未正常完成或中断未获确认，请检查远端输出";
            log.info("[Arthas] 受限诊断结束 projectId={} hostId={} completed={} interruptConfirmed={}",
                    request.projectId(), host.getId(), completed, interrupted);
            return new Result(completed, message, output.replace(marker, "[诊断状态]"));
        } finally {
            lock.unlock();
        }
    }

    private void validate(Request request) {
        if (request == null || request.projectId() <= 0 || request.className() == null
                || request.methodName() == null || request.className().length() > 256
                || request.methodName().length() > 128
                || !request.className().matches("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+")
                || !request.methodName().matches("[A-Za-z_$][A-Za-z0-9_$]*")
                || request.className().matches("(?:java|javax|jdk|sun|com\\.sun)\\..*")
                || request.maxSamples() < 1 || request.maxSamples() > 5
                || request.timeoutSeconds() < 1 || request.timeoutSeconds() > 15
                || request.telnetPort() < 1 || request.telnetPort() > 65535) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "仅支持精确业务类名与方法名、1~5 次采样、1~15 秒以及有效端口；不接受通配符或表达式");
        }
    }
}
