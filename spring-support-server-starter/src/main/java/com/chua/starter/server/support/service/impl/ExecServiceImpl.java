package com.chua.starter.server.support.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.chua.common.support.lang.code.ReturnResult;
import com.chua.starter.server.support.config.ServerProperties;
import com.chua.starter.server.support.connection.ConnectionManager;
import com.chua.starter.server.support.connection.WindowsSshShell;
import com.chua.starter.server.support.constants.ServerConstants;
import com.chua.starter.server.support.entity.MsExecJob;
import com.chua.starter.server.support.entity.MsExecLog;
import com.chua.starter.server.support.entity.MsServerHost;
import com.chua.starter.server.support.event.ExecJobChangedEvent;
import com.chua.starter.server.support.mapper.MsExecJobMapper;
import com.chua.starter.server.support.mapper.MsExecLogMapper;
import com.chua.starter.server.support.model.SshCredential;
import com.chua.starter.server.support.service.ExecService;
import com.chua.starter.server.support.service.ServerHostService;
import com.chua.starter.server.support.util.SshClients;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.scheduling.support.SimpleTriggerContext;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import com.chua.common.support.utils.CollectionUtils;

/**
 * 批量执行服务实现
 * <p>
 * 命令执行与文件分发按主机并发执行（并发度取 {@code server.support.exec-concurrency}，
 * 线程池以显式 thread游泳池执行器 构造并命名），每台主机独立记录执行日志。
 * 计划任务的到期判定与下次运行时间预计算基于 Spring crontrigger。
 * </p>
 *
 * @author CH
 * @since 4.0.0.42
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExecServiceImpl implements ExecService {

    /**
     * 默认单机命令超时（秒）
    */
    private static final int DEFAULT_TIMEOUT_SECONDS = 60;

    /**
     * 日志查询条数上限
    */
    private static final int LOG_LIMIT = 200;

    /**
     * 输出落库截断长度，防止超长输出撑爆行存储
    */
    private static final int OUTPUT_TRUNCATE = 64 * 1024;

    /**
     * 默认分发目标目录
    */
    private static final String DEFAULT_DIRECTORY = "/tmp";

    /**
     * JSON 解析器（主机标识 数组解析）
    */
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 任务 映射器
    */
    private final MsExecJobMapper jobMapper;

    /**
     * 执行日志 映射器
    */
    private final MsExecLogMapper logMapper;

    /**
     * 主机服务
    */
    private final ServerHostService serverHostService;

    /**
     * 连接缓存管理器
    */
    private final ConnectionManager connectionManager;

    /**
     * Windows WinRM 执行通道
     */
    private final WindowsSshShell windowsSshShell;

    /**
     * 服务属性
     */
    private final ServerProperties properties;

    /**
     * 事件发布器（通知 CronTrigger 调度器同步任务）
     */
    private final ApplicationEventPublisher eventPublisher;

    @Override
    public ReturnResult<List<MsExecLog>> runCommand(List<Long> hostIds, String command, Integer timeoutSeconds, Long jobId) {
        // 参数校验前置
        if (CollectionUtils.isEmpty(hostIds)) {
            return ReturnResult.error("目标主机不能为空");
        }
        if (command == null || command.isBlank()) {
            return ReturnResult.error("命令内容不能为空");
        }
        List<MsServerHost> hosts = loadHosts(hostIds);
        if (hosts.isEmpty()) {
            return ReturnResult.error("有效主机为空");
        }
        int timeout = timeoutSeconds == null || timeoutSeconds <= 0 ? DEFAULT_TIMEOUT_SECONDS : timeoutSeconds;
        List<MsExecLog> logs = executeParallel(hosts, ServerConstants.EXEC_TYPE_COMMAND, jobId,
                command, timeout, null);
        return ReturnResult.ok(logs);
    }

    @Override
    public ReturnResult<List<MsExecLog>> distributeFile(List<Long> hostIds, String directory, MultipartFile file) {
        if (CollectionUtils.isEmpty(hostIds)) {
            return ReturnResult.error("目标主机不能为空");
        }
        if (file == null || file.isEmpty()) {
            return ReturnResult.error("分发文件不能为空");
        }
        String dir = directory == null || directory.isBlank() ? DEFAULT_DIRECTORY : directory;
        List<MsServerHost> hosts = loadHosts(hostIds);
        if (hosts.isEmpty()) {
            return ReturnResult.error("有效主机为空");
        }
        Path tempFile;
        try {
            tempFile = Files.createTempFile("ms-exec-dist-", ".bin");
            file.transferTo(tempFile.toFile());
        } catch (IOException e) {
            return ReturnResult.error("保存上传文件失败: " + e.getMessage());
        }
        try {
            List<MsExecLog> logs = executeParallel(hosts, ServerConstants.EXEC_TYPE_FILE, null,
                    dir + "/" + sanitize(file.getOriginalFilename()), DEFAULT_TIMEOUT_SECONDS * 10, tempFile);
            long failed = logs.stream().filter(l -> !ServerConstants.EXEC_STATUS_SUCCESS.equals(l.getServerExecLogStatus())).count();
            if (failed > 0) {
                // 部分失败：携带完整日志返回，便于前端逐主机展示
                return ReturnResult.<List<MsExecLog>>error(failed + " 台主机分发失败，详见日志").data(logs);
            }
            return ReturnResult.ok(logs, "分发成功");
        } finally {
            /**
             * cleanupquietly。
             * @param tempFile temp文件
             */
            cleanupQuietly(tempFile);
        }
    }

    @Override
    public ReturnResult<MsExecJob> createJob(MsExecJob job) {
        var validate = validateJob(job);
        if (validate != null) {
            return validate;
        }
        if (job.getServerExecJobTimeout() == null || job.getServerExecJobTimeout() <= 0) {
            job.setServerExecJobTimeout(DEFAULT_TIMEOUT_SECONDS);
        }
        if (job.getServerExecJobEnabled() == null) {
            job.setServerExecJobEnabled(1);
        }
        normalizeJobType(job);
        // 仅定时任务预计算首次运行时间（脚本任务不调度）
        job.setServerExecJobNextRunTime(isCron(job)
                ? nextFireTime(job.getServerExecJobCron(), LocalDateTime.now()) : null);
        jobMapper.insert(job);
        eventPublisher.publishEvent(new ExecJobChangedEvent(job.getId(), false));
        return ReturnResult.ok(jobMapper.selectById(job.getId()));
    }

    @Override
    public ReturnResult<MsExecJob> updateJob(Long id, MsExecJob job) {
        MsExecJob exists = jobMapper.selectById(id);
        if (exists == null) {
            return ReturnResult.error("任务不存在: " + id);
        }
        if (!isBlank(job.getServerExecJobName())) {
            exists.setServerExecJobName(job.getServerExecJobName());
        }
        if (!isBlank(job.getServerExecJobCommand())) {
            exists.setServerExecJobCommand(job.getServerExecJobCommand());
        }
        if (job.getServerExecJobHostIds() != null) {
            exists.setServerExecJobHostIds(job.getServerExecJobHostIds());
        }
        if (job.getServerExecJobTimeout() != null && job.getServerExecJobTimeout() > 0) {
            exists.setServerExecJobTimeout(job.getServerExecJobTimeout());
        }
        if (job.getServerExecJobEnabled() != null) {
            exists.setServerExecJobEnabled(job.getServerExecJobEnabled());
        }
        if (job.getServerExecJobRemark() != null) {
            exists.setServerExecJobRemark(job.getServerExecJobRemark());
        }
        if (!isBlank(job.getServerExecJobType())) {
            exists.setServerExecJobType(job.getServerExecJobType());
        }
        if (!isBlank(job.getServerExecJobCron())) {
            exists.setServerExecJobCron(job.getServerExecJobCron());
        }
        normalizeJobType(exists);
        if (isCron(exists)) {
            try {
                exists.setServerExecJobNextRunTime(nextFireTime(exists.getServerExecJobCron(), LocalDateTime.now()));
            } catch (IllegalArgumentException e) {
                return ReturnResult.error("cron 表达式非法: " + exists.getServerExecJobCron());
            }
        } else {
            exists.setServerExecJobNextRunTime(null);
        }
        jobMapper.updateById(exists);
        eventPublisher.publishEvent(new ExecJobChangedEvent(id, false));
        return ReturnResult.ok(jobMapper.selectById(id));
    }

    @Override
    public ReturnResult<Void> deleteJob(Long id) {
        jobMapper.deleteById(id);
        eventPublisher.publishEvent(new ExecJobChangedEvent(id, true));
        return ReturnResult.success();
    }

    @Override
    public ReturnResult<List<MsExecJob>> listJobs() {
        return ReturnResult.list(jobMapper.selectList(
                new LambdaQueryWrapper<MsExecJob>().orderByDesc(MsExecJob::getId)));
    }

    @Override
    public ReturnResult<MsExecJob> getJob(Long id) {
        MsExecJob job = jobMapper.selectById(id);
        if (job == null) {
            return ReturnResult.error("任务不存在: " + id);
        }
        return ReturnResult.ok(job);
    }

    @Override
    public ReturnResult<List<MsExecLog>> runJobNow(Long id, List<Long> hostIds, Integer timeoutSeconds) {
        MsExecJob job = jobMapper.selectById(id);
        if (job == null) {
            return ReturnResult.error("任务不存在: " + id);
        }
        List<Long> targets = (CollectionUtils.isEmpty(hostIds))
                ? parseHostIds(job.getServerExecJobHostIds()) : hostIds;
        int timeout = (timeoutSeconds == null || timeoutSeconds <= 0)
                ? (job.getServerExecJobTimeout() == null ? DEFAULT_TIMEOUT_SECONDS : job.getServerExecJobTimeout())
                : timeoutSeconds;
        return runCommand(targets, job.getServerExecJobCommand(), timeout, job.getId());
    }

    @Override
    public void runScheduledJob(Long id) {
        MsExecJob job = jobMapper.selectById(id);
        if (job == null || job.getServerExecJobEnabled() == null || job.getServerExecJobEnabled() != 1 || !isCron(job)) {
            return;
        }
        try {
            runCommand(parseHostIds(job.getServerExecJobHostIds()), job.getServerExecJobCommand(),
                    job.getServerExecJobTimeout(), job.getId());
        } catch (Exception e) {
            log.warn("[exec] 计划任务执行异常 jobId={}: {}", job.getId(), e.getMessage());
        } finally {
            LocalDateTime now = LocalDateTime.now();
            job.setServerExecJobLastRunTime(now);
            job.setServerExecJobNextRunTime(nextFireTime(job.getServerExecJobCron(), now));
            jobMapper.updateById(job);
        }
    }

    @Override
    public ReturnResult<List<MsExecLog>> listLogs(String type, Long hostId, Long jobId) {
        var wrapper = new LambdaQueryWrapper<MsExecLog>();
        if (!isBlank(type)) {
            wrapper.eq(MsExecLog::getServerExecLogType, type);
        }
        if (hostId != null) {
            wrapper.eq(MsExecLog::getServerExecLogHostId, hostId);
        }
        if (jobId != null) {
            wrapper.eq(MsExecLog::getServerExecLogJobId, jobId);
        }
        wrapper.orderByDesc(MsExecLog::getId).last("LIMIT " + LOG_LIMIT);
        return ReturnResult.list(logMapper.selectList(wrapper));
    }

    // ==================== 并发执行内核 ====================

    /**
     * 按主机并发执行：命令或文件分发
     *
     * @param hosts          主机列表
     * @param type           日志类型 命令 / 文件
     * @param jobId          关联任务 标识，可为空
     * @param commandOrPath  命令或"目录/文件名"
     * @param timeoutSeconds 超时（秒）
     * @param localFile      分发的本地文件，命令场景为 空
     * @return 各主机执行日志
     */
    private List<MsExecLog> executeParallel(List<MsServerHost> hosts, String type, Long jobId,
                                            String commandOrPath, int timeoutSeconds, Path localFile) {
        ExecutorService pool = newPool(Math.min(properties.getExecConcurrency(), Math.max(1, hosts.size())));
        try {
            List<Future<MsExecLog>> futures = new ArrayList<>(hosts.size());
            for (MsServerHost host : hosts) {
                futures.add(pool.submit(() -> executeSingle(host, type, jobId, commandOrPath,
                        timeoutSeconds, localFile)));
            }
            List<MsExecLog> logs = new ArrayList<>(futures.size());
            // 总等待留出余量，避免个别主机拖死整体请求
            long overallWaitMs = (timeoutSeconds + 30L) * 1000L;
            for (Future<MsExecLog> future : futures) {
                try {
                    logs.add(future.get(overallWaitMs, TimeUnit.MILLISECONDS));
                } catch (Exception e) {
                    logs.add(buildFailureLog(type, null, commandOrPath, "执行等待超时或中断: " + e.getMessage()));
                }
            }
            return logs;
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 本机执行的进程构造：Windows 下按命令语法选择 shell。
     *
     * <p>项目脚本、端点探测、日志读取用的都是 PowerShell，而 {@code cmd.exe /c}
     * 解释不了 {@code $var}、{@code function}、{@code Get-Content} 这类语法，
     * 表现是「命令看起来执行了，但输出为空 / 退出码非 0」，端点探测于是把
     * 全部端点判成不可用。</p>
     *
     * <p>PowerShell 脚本改走 {@code -EncodedCommand}：脚本先转 UTF-16LE 再 Base64，
     * 避免命令行里的引号、换行、中文被 shell 二次解释；脚本开头把
     * {@code [Console]::OutputEncoding} 固定成 UTF-8，否则中文输出按 GBK 落盘，
     * 而读取端按 UTF-8 解码，日志就成了乱码。</p>
     *
     * @param command 待执行的命令
     * @return 已配置好的进程构造器
     */
    private ProcessBuilder localProcessBuilder(String command) {
        boolean windows = System.getProperty("os.name", "")
                .toLowerCase(java.util.Locale.ROOT).contains("win");
        if (!windows) {
            return new ProcessBuilder("/bin/sh", "-c", command);
        }
        if (!looksLikePowerShell(command)) {
            return new ProcessBuilder("cmd.exe", "/c", command);
        }
        String script = "[Console]::OutputEncoding=[Text.Encoding]::UTF8;"
                + "$ProgressPreference='SilentlyContinue';"
                + "$PSDefaultParameterValues['Get-Content:Encoding']='UTF8';"
                + command;
        String encoded = java.util.Base64.getEncoder()
                .encodeToString(script.getBytes(java.nio.charset.StandardCharsets.UTF_16LE));
        return new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                "-ExecutionPolicy", "Bypass", "-EncodedCommand", encoded);
    }

    /**
     * 判断一段命令是不是 PowerShell 语法（本机 Windows 执行时用来选 shell）。
     *
     * @param command 待执行命令
     * @return true 表示按 PowerShell 执行
     */
    private boolean looksLikePowerShell(String command) {
        if (command == null || command.isBlank()) {
            return false;
        }
        String text = command.toLowerCase(java.util.Locale.ROOT);
        return text.contains("$")
                || text.contains("get-")
                || text.contains("set-")
                || text.contains("write-output")
                || text.contains("write-host")
                || text.contains("invoke-")
                || text.contains("test-path")
                || text.contains("new-item")
                || text.contains("remove-item")
                || text.contains("start-process")
                || text.contains("function ")
                  // 「动词-名词」是 PowerShell 专有写法（cmd 的内建命令用 /开关，不存在 Verb-Noun）。
                  // 少了这条判定，只含 cmdlet、不含 $ / Get- 的命令（实测 Copy-Item 投放升级包）
                  // 会被交给 cmd.exe 执行，报「'Copy-Item' 不是内部或外部命令」且退出码非 0，
                  // 表现成「投放失败但看不出原因」，整批升级于是全军覆没。
                || PS_CMDLET.matcher(text).find();
    }

    /**
     * PowerShell「动词-名词」cmdlet 识别：只认 PowerShell 常见动词，避免把
     * {@code git-flow}、{@code docker-compose} 这类带连字符的普通命令误判成脚本。
     */
    private static final java.util.regex.Pattern PS_CMDLET = java.util.regex.Pattern.compile(
            "\\b(get|set|new|add|remove|clear|copy|move|rename|test|write|read|out|select|where"
                      + "|foreach|invoke|start|stop|restart|measure|sort|group|join|split|convert|export"
                      + "|import|enable|disable|register|unregister|update|install|uninstall|save"
                      + "|compare|resolve|wait|watch|show|hide|expand|compress|backup|restore|reset)-[a-z][a-z0-9]*\\b");

    /**
     * 单主机执行：命令走 SSH 执行，文件走 SFTP 上传
     *
     * @param host           主机
     * @param type           日志类型
     * @param jobId          任务 标识
     * @param commandOrPath  命令或远端目标路径
     * @param timeoutSeconds 超时（秒）
     * @param localFile      本地文件（文件分发场景）
     * @return 执行日志
     */
    private MsExecLog executeSingle(MsServerHost host, String type, Long jobId,
                                    String commandOrPath, int timeoutSeconds, Path localFile) {
        long startMs = System.currentTimeMillis();
        MsExecLog item = new MsExecLog();
        item.setServerExecLogType(type);
        item.setServerExecLogHostId(host.getId());
        item.setServerExecLogHostName(host.getServerHostName());
        item.setServerExecLogJobId(jobId);
        // 台账列是 VARCHAR(512)，长脚本（如 Base64 诊断命令）只留可辨识前缀，执行仍用完整命令。
        item.setServerExecLogCommand(persistableCommand(commandOrPath));
        item.setServerExecLogStartTime(LocalDateTime.now());
        // 本机自采集主机不经 SSH：跑的就是平台所在机器，直接本地执行，
        // 免去回环密钥/口令依赖（未配 authorized_keys 也能用）
        if ("LOCAL".equalsIgnoreCase(host.getServerHostCollectMode()) && localFile == null) {
            try {
                ProcessBuilder builder = localProcessBuilder(commandOrPath);
                builder.redirectErrorStream(true);
                Process process = builder.start();
                String output = new String(process.getInputStream().readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
                boolean finished = process.waitFor(Math.max(1, timeoutSeconds), java.util.concurrent.TimeUnit.SECONDS);
                if (!finished) {
                    process.destroyForcibly();
                    throw new IllegalStateException("本机命令执行超时: " + timeoutSeconds + "s");
                }
                item.setServerExecLogOutput(truncate(output));
                item.setServerExecLogExitCode(process.exitValue());
                if (process.exitValue() != 0) {
                    throw new IllegalStateException("退出码非 0: " + process.exitValue()
                            + (output.isBlank() ? "" : " " + output.trim()));
                }
                item.setServerExecLogStatus(ServerConstants.EXEC_STATUS_SUCCESS);
            } catch (Exception e) {
                return fail(item, e.getMessage(), startMs);
            }
            fillCost(item, startMs);
            persistQuietly(item);
            return item;
        }
        ReturnResult<SshCredential> resolved = serverHostService.resolveCredential(host.getId(), null);
        if (!resolved.isOk()) {
            return fail(item, resolved.getMsg(), startMs);
        }
        try {
            if (WindowsSshShell.isWindows(host) && localFile == null) {
                // Windows 经 OpenSSH 执行（PowerShell EncodedCommand over SSH）
                WindowsSshShell.Result r = windowsSshShell.exec(host, resolved.getData(), commandOrPath, timeoutSeconds);
                item.setServerExecLogOutput(truncate(r.stdout()));
                item.setServerExecLogExitCode(r.exitCode());
                if (r.exitCode() != 0) {
                    throw new IllegalStateException(withPowerShellLaunchHint((r.stderr() == null || r.stderr().isBlank())
                            ? "退出码非 0: " + r.exitCode() : r.stderr().trim()));
                }
            } else if (localFile != null) {
                /**
                 * uploadviasftp。
                 * @param host 主机
                 * @param resolved.getData( resolved.获取数据(
                 */
                uploadViaSftp(host, resolved.getData(), commandOrPath, localFile);
            } else {
                /**
                 * 执行viassh。
                 * @param host 主机
                 * @param resolved.getData( resolved.获取数据(
                 */
                execViaSsh(host, resolved.getData(), commandOrPath, timeoutSeconds, item);
            }
            item.setServerExecLogStatus(ServerConstants.EXEC_STATUS_SUCCESS);
            item.setServerExecLogExitCode(item.getServerExecLogExitCode() == null ? 0 : item.getServerExecLogExitCode());
        } catch (Exception e) {
            return fail(item, e.getMessage(), startMs);
        }
        /**
         * fillcost。
         * @param item item
         * @param startMs 启动ms
         */
        fillCost(item, startMs);
        /**
         * persistquietly。
         * @param item item
         */
        persistQuietly(item);
        return item;
    }

    /**
     * SSH 执行命令并填充结果
     *
     * @param host       主机
     * @param credential 凭据
     * @param command    命令
     * @param timeout    超时（秒）
     * @param item       待填充日志
     * @throws Exception 连接或执行失败时抛出
     */
    /**
     * 为「PowerShell 起不来」这类失败补上可执行的排查提示。
     *
     * <p>远端只回 {@code Access is denied.} 时，最容易被误判成「账户权限不足」，
     * 于是去查账户/ACL/sshd 配置，全都正常后无从下手。实测存在一类完全不同的成因：
     * 第三方安全产品按<b>精确路径</b>拦截
     * {@code C:\Windows\System32\WindowsPowerShell\v1.0\powershell.exe} 的执行 ——
     * 同一条二进制拷到别的目录就能跑、只有原路径被拒；此时账户、ACL、sshd 配置
     * 与 AppLocker/WDAC/Defender 全部正常，且平台无自愈路径
     * （{@code ensure-ssh} 自身就走这条 exec 通道）。</p>
     *
     * @param reason 原始失败原因
     * @return 追加提示后的原因；不匹配特定措辞时原样返回
     */
    private String withPowerShellLaunchHint(String reason) {
        if (reason == null) {
            return null;
        }
        String lower = reason.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("access is denied") || reason.contains("拒绝访问")) {
            return reason.trim() + "（排查提示：该错误未必是权限问题。若主机装有第三方安全产品，"
                    + "它可能按精确路径拦截 powershell.exe 的执行 —— 判据是"
                    + "「把 powershell.exe 复制到其它目录能运行、而原路径被拒」。"
                    + "详见 src/acceptance/WIN-EXEC-DENIED-CHECKLIST.md）";
        }
        return reason;
    }

    /**
     * 通过 SSH 通道在主机上执行命令。
     *
     * @param host       目标主机
     * @param credential SSH 凭据
     * @param command    待执行命令
     * @param timeout    超时秒数
     * @param item       执行日志项（回填输出与退出码）
     * @throws Exception 连接失败、命令执行失败或退出码非 0
     */
    private void execViaSsh(MsServerHost host, SshCredential credential, String command,
                            int timeout, MsExecLog item) throws Exception {
        SshClients.Handle handle = null;
        boolean broken = false;
        try {
            handle = connectionManager.borrow(host, credential);
            var result = handle.client().exec().command(command).execute();
            item.setServerExecLogOutput(truncate(result.stdout()));
            item.setServerExecLogExitCode(result.exitCode());
            if (result.exitCode() != 0 && isBlank(result.stderr())) {
                throw new IllegalStateException("退出码非 0: " + result.exitCode());
            }
            if (result.exitCode() != 0) {
                throw new IllegalStateException(withPowerShellLaunchHint(result.stderr()));
            }
        } catch (Exception e) {
            // 通道打不开（SshChannelOpenException）/连接已断等：这条池化连接已经不可信。
            // 不作废的话后续请求会一直复用它，表现为「SSH 连接成功但命令永远失败」，
            // 要等下一次健康巡检才自愈。Windows 分支同样依赖这里兜底。
            broken = true;
            throw e;
        } finally {
            if (handle != null) {
                connectionManager.release(host.getId());
            }
            if (broken) {
                connectionManager.invalidate(host.getId());
            }
        }
    }

    /**
     * SFTP 上传文件
     *
     * @param host       主机
     * @param credential 凭据
     * @param remotePath 远端完整路径
     * @param localFile  本地文件
     * @throws Exception 上传失败时抛出
     */
    private void uploadViaSftp(MsServerHost host, SshCredential credential,
                               String remotePath, Path localFile) throws Exception {
        var client = buildConnectedSftp(host, credential);
        try {
            client.upload().local(localFile.toString()).remote(remotePath).exec();
        } finally {
            client.disconnect();
        }
    }

    /**
     * 构建已连接的 SFTP 客户端
     * <p>
     * 私钥经临时文件装配，连接后立即删除临时文件。
     * </p>
     *
     * @param host       主机
     * @param credential 凭据
     * @return 已连接客户端
     * @throws IOException 临时私钥写入失败时抛出
     */
    private com.chua.ssh.support.client.SftpClient buildConnectedSftp(MsServerHost host,
                                                                      SshCredential credential) throws IOException {
        var builder = com.chua.ssh.support.client.SftpClient.builder()
                .host(host.getServerHostAddress())
                .port(host.getServerHostPort() == null ? 22 : host.getServerHostPort())
                .username(credential.username())
                .connectTimeout(8);
        Path tempKey = null;
        try {
            if (credential.hasKey()) {
                tempKey = Files.createTempFile("ms-server-key-", ".pem");
                Files.writeString(tempKey, credential.privateKey());
                builder.privateKey(tempKey.toString());
                if (!isBlank(credential.password())) {
                    builder.password(credential.password());
                }
            } else {
                builder.password(credential.password() == null ? "" : credential.password());
            }
            var client = builder.build();
            client.connect();
            return client;
        } finally {
            /**
             * cleanupquietly。
             * @param tempKey temp键
             */
            cleanupQuietly(tempKey);
        }
    }

    /**
     * 加载并校验目标主机列表
     *
     * @param hostIds 主机 标识 集合
     * @return 存在的主机列表
     */
    private List<MsServerHost> loadHosts(List<Long> hostIds) {
        List<MsServerHost> hosts = new ArrayList<>(hostIds.size());
        for (Long id : hostIds) {
            var result = serverHostService.get(id);
            if (result.isOk()) {
                hosts.add(result.getData());
            }
        }
        return hosts;
    }

    /**
     * 解析 主机标识 JSON 数组
     *
     * @param json JSON 字符串
     * @return ID 列表，解析失败返回空列表
     */
    private List<Long> parseHostIds(String json) {
        if (isBlank(json)) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Long>>() { });
        } catch (IOException e) {
            log.warn("[exec] hostIds 解析失败: {}", json);
            return List.of();
        }
    }

    /**
     * 校验计划任务参数
     *
     * @param job 任务
     * @return 校验失败的错误结果，合法返回 空
     */
    private ReturnResult<MsExecJob> validateJob(MsExecJob job) {
        if (job == null || isBlank(job.getServerExecJobName()) || isBlank(job.getServerExecJobCommand())) {
            return ReturnResult.error("任务名称与命令均不能为空");
        }
        if (parseHostIds(job.getServerExecJobHostIds()).isEmpty()) {
            return ReturnResult.error("至少选择一台目标主机");
        }
        normalizeJobType(job);
        if (isCron(job)) {
            if (isBlank(job.getServerExecJobCron())) {
                return ReturnResult.error("定时任务必须填写 cron 表达式");
            }
            // 借助 crontrigger 构造校验表达式合法性（非法表达式抛出异常）
            try {
                nextFireTime(job.getServerExecJobCron(), LocalDateTime.now());
            } catch (IllegalArgumentException e) {
                return ReturnResult.error("cron 表达式非法: " + job.getServerExecJobCron());
            }
        }
        return null;
    }

    /**
     * 规范化任务类型：空/未知回填 CRON；非定时任务清空 cron（列非空，空串占位）且不调度
     *
     * @param job 任务
     */
    private void normalizeJobType(MsExecJob job) {
        String type = job.getServerExecJobType();
        job.setServerExecJobType(isBlank(type) ? ServerConstants.EXEC_JOB_TYPE_CRON : type.trim().toUpperCase());
        if (!isCron(job)) {
            job.setServerExecJobCron("");
        }
    }

    /**
     * 是否定时任务（类型为空按定时处理）
     *
     * @param job 任务
     * @return true=定时
     */
    private boolean isCron(MsExecJob job) {
        if (job == null) {
            return false;
        }
        String type = job.getServerExecJobType();
        return isBlank(type) || ServerConstants.EXEC_JOB_TYPE_CRON.equalsIgnoreCase(type.trim());
    }

    /**
     * 计算下一次运行时间
     *
     * @param cron cron 表达式
     * @param base 时间基准
     * @return 下次运行时间，计算失败返回 空
     */
    private LocalDateTime nextFireTime(String cron, LocalDateTime base) {
        Instant baseInstant = base.atZone(ZoneId.systemDefault()).toInstant();
        var context = new SimpleTriggerContext(baseInstant.minusSeconds(60), baseInstant.minusSeconds(60), baseInstant);
        Instant next = new CronTrigger(cron).nextExecution(context);
        return next == null ? null : LocalDateTime.ofInstant(next, ZoneId.systemDefault());
    }

    /**
     * 创建带命名线程的固定线程池
     * <p>
     * 显式构造，队列有界，拒绝策略为调用方执行。
     * </p>
     *
     * @param size 线程数
     * @return 线程池
     */
    private ExecutorService newPool(int size) {
        AtomicInteger counter = new AtomicInteger();
        ThreadFactory factory = runnable -> {
// 守护/后台线程：有独立生命周期，不适合交给通用执行器
            Thread thread = new Thread(runnable, "server-exec-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
        return new java.util.concurrent.ThreadPoolExecutor(size, size, 30L, TimeUnit.SECONDS,
                new java.util.concurrent.LinkedBlockingQueue<>(200), factory,
                new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
    }

    /**
     * 构造失败日志
     *
     * @param type   类型
     * @param host   主机，可为空
     * @param target 命令/路径
     * @param reason 失败原因
     * @return 日志对象
     */
    private MsExecLog buildFailureLog(String type, MsServerHost host, String target, String reason) {
        MsExecLog item = new MsExecLog();
        item.setServerExecLogType(type);
        item.setServerExecLogHostId(host == null ? null : host.getId());
        item.setServerExecLogHostName(host == null ? null : host.getServerHostName());
        item.setServerExecLogCommand(persistableCommand(target));
        item.setServerExecLogStatus(ServerConstants.EXEC_STATUS_FAIL);
        item.setServerExecLogError(persistableError(reason));
        /**
         * fillcost。
         * @param item item
         * @param System.currentTimeMillis( 系统.当前时间millis(
         */
        fillCost(item, System.currentTimeMillis());
        /**
         * persistquietly。
         * @param item item
         */
        persistQuietly(item);
        return item;
    }

    /**
     * 标记日志失败并落库
     *
     * @param item    日志
     * @param reason  原因
     * @param startMs 开始毫秒
     * @return 同一日志对象
     */
    private MsExecLog fail(MsExecLog item, String reason, long startMs) {
        item.setServerExecLogStatus(ServerConstants.EXEC_STATUS_FAIL);
        item.setServerExecLogError(persistableError(reason));
        /**
         * fillcost。
         * @param item item
         * @param startMs 启动ms
         */
        fillCost(item, startMs);
        /**
         * persistquietly。
         * @param item item
         */
        persistQuietly(item);
        return item;
    }

    /**
     * 填充结束时间与耗时
     *
     * @param item    日志
     * @param startMs 开始毫秒
     */
    private void fillCost(MsExecLog item, long startMs) {
        long endMs = System.currentTimeMillis();
        item.setServerExecLogEndTime(LocalDateTime.now());
        item.setServerExecLogCostMs(endMs - startMs);
    }

    /**
     * 静默落库（审计不阻断主流程）
     *
     * @param item 日志
     */
    private void persistQuietly(MsExecLog item) {
        try {
            logMapper.insert(item);
        } catch (Exception e) {
            log.warn("[exec] 执行日志落库失败: {}", e.getMessage());
        }
    }

    /**
     * 截断超长输出
     *
     * @param output 原始输出
     * @return 截断后输出
     */
    /** 入库命令摘要：与 {@code server_exec_log_command VARCHAR(512)} 对齐。 */
    private String persistableCommand(String command) {
        if (command == null || command.length() <= 480) {
            return command;
        }
        return command.substring(0, 480) + "...[已截断]";
    }

    /** 入库错误摘要：与 {@code server_exec_log_error VARCHAR(1024)} 对齐。 */
    private String persistableError(String reason) {
        if (reason == null || reason.length() <= 1000) {
            return reason;
        }
        return reason.substring(0, 1000) + "...[已截断]";
    }

    private String truncate(String output) {
        if (output == null || output.length() <= OUTPUT_TRUNCATE) {
            return output;
        }
        return output.substring(0, OUTPUT_TRUNCATE) + "\n...[已截断]";
    }

    /**
     * 清洗文件名
     *
     * @param original 原始名
     * @return 安全名
     */
    private String sanitize(String original) {
        String name = original == null ? "file" : original.replace("\\", "_").replace("/", "_");
        return name.isEmpty() ? "file" : name;
    }

    /**
     * 静默清理临时文件
     *
     * @param path 文件路径
     */
    private void cleanupQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // 清理失败交由操作系统兜底
        }
    }

    /**
     * 空串判断
     *
     * @param value 待判断字符串
     * @return 是否为空
     */
    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}