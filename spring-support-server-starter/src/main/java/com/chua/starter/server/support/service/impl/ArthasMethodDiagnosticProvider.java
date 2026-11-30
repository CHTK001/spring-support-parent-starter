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
        if (!isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "方法诊断仅允许已认证管理员执行");
        }
        validate(request);
        MsServerProject project = projects.selectById(request.projectId());
        var projectType = project == null ? null : projectTypes.resolveOrGeneric(project.getProjectType());
        if (project == null || projectType == null || !projectType.javaProcess()) {
            return new Result(false, "目标不是可诊断的 JVM 项目", "");
        }
        MsServerRelease release = project.getReleaseId() == null ? null : releases.selectById(project.getReleaseId());
        MsServerHost host = release == null || release.getHostId() == null ? null : hosts.selectById(release.getHostId());
        if (host == null || project.getProjectPath() == null || project.getProjectPath().isBlank()) {
            return new Result(false, "项目缺少主机或项目目录，无法核对目标进程", "");
        }
        String osType = HostPlatforms.normalize(host.getServerHostOsType());
        if (osType == null || osType.isBlank() || host.getId() == null) {
            return new Result(false, "目标主机平台或标识未知，拒绝执行诊断", "");
        }
        ReentrantLock lock = hostLocks.computeIfAbsent(host.getId(), ignored -> new ReentrantLock());
        if (!lock.tryLock()) {
            return new Result(false, "当前实例已有针对该主机的方法诊断在执行，请待其结束后重试", "");
        }
        String marker = "LOGGER_DIAG_" + UUID.randomUUID().toString().replace("-", "");
        try {
            // -n 放命令前：不同 Arthas 版本对选项位置更宽容；不加可选的 --skipJDKMethod，兼容旧版本。
            String traceCommand = "trace -n " + request.maxSamples() + " "
                    + request.className() + " " + request.methodName();
            String pidFile = project.getProjectPath().replace('\\', '/') + "/app.pid";
            String command = ArthasTelnetCommand.command(
                    HostPlatforms.WINDOWS.equals(osType),
                    pidFile, request.telnetPort(), traceCommand, request.timeoutSeconds(), marker);
            log.info("[Arthas] 受限诊断开始 projectId={} hostId={} class={} method={} samples={} timeout={}s",
                    request.projectId(), host.getId(), request.className(), request.methodName(),
                    request.maxSamples(), request.timeoutSeconds());
            // 留出 Python 启动、PID 校验、初始提示符与中断确认的余量；上限 45s 仍低于 Windows SSH 的 55s 内联阈值。
            var response = execService.runCommand(List.of(host.getId()), command, request.timeoutSeconds() + 30, null);
            List<MsExecLog> logs = response.getData();
            if (!response.isOk() || logs == null || logs.isEmpty() || logs.getFirst() == null) {
                return new Result(false, "远端诊断执行失败；需已挂载 Arthas、Python 3 与有效 app.pid", "");
            }
            MsExecLog execution = logs.getFirst();
            String output = execution.getServerExecLogOutput();
            output = output == null ? "" : output;
            boolean completed = output.lines().anyMatch((marker + " COMPLETED")::equals)
                    && Integer.valueOf(0).equals(execution.getServerExecLogExitCode());
            boolean interrupted = output.lines().anyMatch((marker + " INTERRUPTED")::equals);
            boolean rejected = output.lines().anyMatch((marker + " FAILED")::equals);
            String message = completed ? "命令已正常结束；是否命中调用请检查输出"
                    : interrupted ? "达到时间或输出上限，已发送中断并收到终端提示符"
                    : rejected ? "目标校验或远端环境检查未通过，请检查输出"
                    : "诊断未正常完成或中断未获确认，请检查远端输出";
            log.info("[Arthas] 受限诊断结束 projectId={} hostId={} completed={} interruptConfirmed={}",
                    request.projectId(), host.getId(), completed, interrupted);
            return new Result(completed, message, output.replace(marker, "[诊断状态]"));
        } catch (Exception e) {
            log.warn("[Arthas] 受限诊断执行异常 projectId={} hostId={}: {}",
                    request.projectId(), host.getId(), e.getMessage());
            return new Result(false, "远端诊断执行异常，请检查目标主机连接与运行日志", "");
        } finally {
            lock.unlock();
        }
    }

    /** 未装鉴权、身份解析异常、多个身份实现时一律按非管理员处理。 */
    private boolean isAdmin() {
        try {
            AuthService auth = authServices.getIfUnique();
            CurrentUser user = auth == null ? null : auth.getCurrentUser();
            return user != null && user.isAdmin();
        } catch (Exception | LinkageError e) {
            log.debug("[Arthas] 管理员身份解析失败: {}", e.getMessage());
            return false;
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
