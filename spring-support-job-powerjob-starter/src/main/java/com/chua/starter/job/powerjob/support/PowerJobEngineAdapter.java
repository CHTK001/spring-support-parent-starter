package com.chua.starter.job.powerjob.support;

import com.chua.common.support.lang.code.PageResult;
import com.chua.starter.job.support.dispatch.JobQuery;
import com.chua.starter.job.support.dispatch.JobRuntime;
import com.chua.starter.job.support.dispatch.JobSpec;
import com.chua.starter.job.support.engine.JobEngine;
import com.chua.starter.job.support.engine.JobEngineCapabilities;
import com.chua.starter.job.support.engine.JobExecutionMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tech.powerjob.client.PowerJobClient;
import tech.powerjob.common.enums.ExecuteType;
import tech.powerjob.common.enums.ProcessorType;
import tech.powerjob.common.enums.TimeExpressionType;
import tech.powerjob.common.request.http.SaveJobInfoRequest;
import tech.powerjob.common.request.query.JobInfoQuery;
import tech.powerjob.common.response.JobInfoDTO;
import tech.powerjob.common.response.ResultDTO;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * PowerJob 引擎适配器：把基座 {@link JobEngine} 的治理面翻译成 PowerJob OpenAPI 调用。
 *
 * <h3>映射口径</h3>
 * <ul>
 *   <li>{@code jobKey} → {@code jobName}（按名幂等 upsert；先按 {@code jobNameEq} 回查，命中即更新）；</li>
 *   <li>{@code group} → {@code tag}（查询按 {@code tagEq} 过滤）；</li>
 *   <li>{@code scheduleType}：{@code CRON→CRON}、{@code FIXED→FIXED_RATE}、{@code DELAY→FIXED_DELAY}、
 *   {@code NONE→API}（手动，配合 {@code enable=false} 表达「只登记不自动调度」）；</li>
 *   <li>{@code executeType} 恒 {@code STANDALONE}，{@code processorType} 恒 {@code EXTERNAL}，
 *   {@code processorInfo} 填 {@code jobKey}；</li>
 *   <li>{@code concurrentPolicy}：{@code SKIP→maxInstanceNum=1}（上一轮未结束即跳过），
 *   {@code ALLOW→配置的 maxInstanceNum}；</li>
 *   <li>{@code executeTimeout}（秒）→ {@code instanceTimeLimit}（毫秒，0 表示不限，不传）；</li>
 *   <li>{@code failRetry} → {@code instanceRetryNum}。</li>
 * </ul>
 *
 * <p>任务定义的事实源仍是基座 {@code sys_job} 台账；本类不读库、不写库，只按调用方给的规格
 * 与 PowerJob 交互。失败一律抛异常（不返回 false），让治理层看到真实原因。</p>
 *
 * <p>PowerJob 侧没有「按任务读运行态」之外的历史概念，{@code lastFireMs} 取
 * {@code gmtModified} 与本地触发时刻的较大值，仅作展示读数；权威执行历史仍在 {@code sys_job_log}。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RequiredArgsConstructor
public class PowerJobEngineAdapter implements JobEngine {

    /**
     * 引擎名（与 {@code plugin.job.engine} 的取值一致）
     */
    public static final String NAME = "powerjob";

    /**
     * 缺省分组（与基座台账口径一致）
     */
    private static final String DEFAULT_GROUP = "default";

    /**
     * 能力快照：PowerJob 支持广播与并行分片，但本适配器只登记 STANDALONE，
     * 其余模式留给后续接入（能力位如实反映「当前能否用」，不是 PowerJob 理论上限）。
     */
    private static final JobEngineCapabilities CAPABILITIES = new JobEngineCapabilities(
            Set.of(JobExecutionMode.STANDALONE.name()),
            false,
            false,
            false,
            true,
            true,
            false,
            false);

    /**
     * PowerJob 客户端（由自动配置按 {@link PowerJobProperties} 创建，生命周期随上下文关闭）
     */
    private final PowerJobClient client;

    /**
     * 配置
     */
    private final PowerJobProperties properties;

    /**
     * jobKey → PowerJob jobId 的进程内缓存：避免每次治理调用都多打一次回查请求。
     */
    private final ConcurrentMap<String, Long> jobIdCache = new ConcurrentHashMap<>();

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public JobEngineCapabilities capabilities() {
        return CAPABILITIES;
    }

    @Override
    public boolean declare(JobSpec spec) {
        Objects.requireNonNull(spec, "spec");
        String jobKey = requireJobKey(spec.getJobKey());
        SaveJobInfoRequest request = toRequest(spec, jobKey);
        Long existingId = findJobId(jobKey);
        if (existingId != null) {
            request.setId(existingId);
        }
        ResultDTO<Long> result = client.saveJob(request);
        Long id = require(result, "保存任务 " + jobKey);
        jobIdCache.put(jobKey, id);
        log.info("[job-powerjob] 任务已登记 jobKey={} powerJobId={} scheduleType={} enabled={}",
                jobKey, id, request.getTimeExpressionType(), request.isEnable());
        return true;
    }

    @Override
    public boolean updateSchedule(String jobKey, String scheduleType, String scheduleTime) {
        String key = requireJobKey(jobKey);
        SaveJobInfoRequest request = toRequest(existing(key), key);
        request.setTimeExpressionType(toTimeExpressionType(scheduleType));
        request.setTimeExpression(scheduleTime);
        // NONE 是「手动触发」，PowerJob 侧对应 API 类型且必须停用自动调度
        request.setEnable(!JobSpec.TYPE_NONE.equalsIgnoreCase(safe(scheduleType)));
        ResultDTO<Long> result = client.saveJob(request);
        Long id = require(result, "修改调度 " + key);
        jobIdCache.put(key, id);
        return true;
    }

    @Override
    public boolean changeStatus(String jobKey, boolean enabled) {
        Long id = requireId(jobKey);
        ResultDTO<Void> result = enabled ? client.enableJob(id) : client.disableJob(id);
        require(result, (enabled ? "启用任务 " : "停用任务 ") + jobKey);
        return true;
    }

    @Override
    public boolean trigger(String jobKey) {
        Long id = requireId(jobKey);
        require(client.runJob(id), "触发任务 " + jobKey);
        return true;
    }

    @Override
    public boolean remove(String jobKey) {
        Long id = requireId(jobKey);
        require(client.deleteJob(id), "删除任务 " + jobKey);
        jobIdCache.remove(jobKey);
        return true;
    }

    @Override
    public JobRuntime runtime(String jobKey) {
        String key = requireJobKey(jobKey);
        Long id = findJobId(key);
        if (id == null) {
            return null;
        }
        JobInfoDTO dto = require(client.fetchJob(id), "读取任务 " + key);
        return toRuntime(dto);
    }

    @Override
    public List<JobRuntime> list(String group) {
        List<JobInfoDTO> rows = queryJobs(group, null);
        List<JobRuntime> runtimes = new ArrayList<>(rows.size());
        for (JobInfoDTO dto : rows) {
            runtimes.add(toRuntime(dto));
        }
        return runtimes;
    }

    @Override
    public PageResult<JobRuntime> page(JobQuery query) {
        JobQuery q = query == null ? new JobQuery() : query;
        int pageNum = q.getPageNum() == null || q.getPageNum() < 1 ? 1 : q.getPageNum();
        int pageSize = q.getPageSize() == null || q.getPageSize() < 1 ? 10 : q.getPageSize();
        List<JobInfoDTO> rows = queryJobs(q.getGroup(), q.getKeyword());
        // PowerJob 的 JobInfoQuery 无分页，分组/关键字过滤下推到服务端后按页切片
        List<JobRuntime> filtered = new ArrayList<>(rows.size());
        for (JobInfoDTO dto : rows) {
            if (!matchStatus(dto, q.getStatus())) {
                continue;
            }
            JobRuntime runtime = toRuntime(dto);
            // 与 JobRuntimeVO.taskTypeOf / MybatisJobRepository 同口径：NONE 且停用才算派发任务
            if (!matchTaskType(runtime, q.getTaskType())) {
                continue;
            }
            filtered.add(runtime);
        }
        int total = filtered.size();
        int from = Math.min((pageNum - 1) * pageSize, total);
        int to = Math.min(from + pageSize, total);
        List<JobRuntime> slice = new ArrayList<>(filtered.subList(from, to));
        return PageResult.<JobRuntime>builder()
                .pageNo(pageNum)
                .pageSize(pageSize)
                .total(total)
                .totalPages(total == 0 ? 0 : (total + pageSize - 1) / pageSize)
                .data(slice)
                .build();
    }

    /**
     * 读取任务在 PowerJob 侧的定义并转成基座规格（仅用于需要「保留原值」的部分更新）。
     *
     * @param jobKey 任务键
     * @return 规格，任务不存在时返回只带 jobKey 的最小规格
     */
    private JobSpec existing(String jobKey) {
        JobRuntime runtime = runtime(jobKey);
        if (runtime == null) {
            JobSpec spec = new JobSpec();
            spec.setJobKey(jobKey);
            spec.setJobName(jobKey);
            return spec;
        }
        JobSpec spec = new JobSpec();
        spec.setJobKey(runtime.getJobKey());
        spec.setJobName(runtime.getJobName());
        spec.setDesc(runtime.getDesc());
        spec.setGroup(runtime.getGroup());
        spec.setScheduleType(runtime.getScheduleType());
        spec.setScheduleTime(runtime.getScheduleTime());
        spec.setEnabled(runtime.isEnabled());
        spec.setExecuteParam(runtime.getExecuteParam());
        spec.setFailRetry(runtime.getFailRetry());
        spec.setExecuteTimeout(runtime.getExecuteTimeout());
        spec.setConcurrentPolicy(runtime.getConcurrentPolicy());
        spec.setAuthor(runtime.getAuthor());
        spec.setGlueType(runtime.getGlueType());
        return spec;
    }

    /**
     * 把基座规格翻译成 PowerJob 的保存请求。
     *
     * @param spec   规格
     * @param jobKey 任务键
     * @return 保存请求
     */
    private SaveJobInfoRequest toRequest(JobSpec spec, String jobKey) {
        SaveJobInfoRequest request = new SaveJobInfoRequest();
        request.setJobName(jobKey);
        request.setJobDescription(spec.getDesc() == null || spec.getDesc().isBlank()
                ? spec.getJobName() : spec.getDesc());
        request.setJobParams(spec.getExecuteParam());
        request.setTag(groupOf(spec.getGroup()));
        request.setTimeExpressionType(toTimeExpressionType(spec.getScheduleType()));
        request.setTimeExpression(spec.getScheduleTime());
        request.setExecuteType(ExecuteType.STANDALONE);
        request.setProcessorType(ProcessorType.EXTERNAL);
        request.setProcessorInfo(jobKey);
        request.setEnable(Boolean.TRUE.equals(spec.getEnabled())
                && !JobSpec.TYPE_NONE.equalsIgnoreCase(safe(spec.getScheduleType())));
        request.setMaxInstanceNum(maxInstanceNum(spec.getConcurrentPolicy()));
        Integer retry = spec.getFailRetry();
        request.setInstanceRetryNum(retry == null || retry < 0 ? 0 : retry);
        Integer timeoutSeconds = spec.getExecuteTimeout();
        if (timeoutSeconds != null && timeoutSeconds > 0) {
            request.setInstanceTimeLimit(timeoutSeconds * 1000L);
        }
        return request;
    }

    /**
     * 并发策略 → 允许并发的实例数。
     *
     * @param concurrentPolicy SKIP / ALLOW
     * @return 允许的实例数
     */
    private int maxInstanceNum(String concurrentPolicy) {
        if (JobSpec.CONCURRENT_ALLOW.equalsIgnoreCase(safe(concurrentPolicy))) {
            return Math.max(1, properties.getMaxInstanceNum());
        }
        return 1;
    }

    /**
     * 基座调度类型 → PowerJob 时间表达式类型。
     *
     * @param scheduleType 基座类型
     * @return PowerJob 类型，缺省按 API（手动）
     */
    private static TimeExpressionType toTimeExpressionType(String scheduleType) {
        String type = safe(scheduleType);
        if (JobSpec.TYPE_CRON.equalsIgnoreCase(type)) {
            return TimeExpressionType.CRON;
        }
        if (JobSpec.TYPE_FIXED.equalsIgnoreCase(type)) {
            return TimeExpressionType.FIXED_RATE;
        }
        if (JobSpec.TYPE_DELAY.equalsIgnoreCase(type)) {
            return TimeExpressionType.FIXED_DELAY;
        }
        return TimeExpressionType.API;
    }

    /**
     * PowerJob 时间表达式类型 → 基座调度类型。
     *
     * @param type PowerJob 类型编码
     * @return 基座类型
     */
    private static String fromTimeExpressionType(Integer type) {
        if (type == null) {
            return JobSpec.TYPE_NONE;
        }
        if (type == TimeExpressionType.CRON.getV()) {
            return JobSpec.TYPE_CRON;
        }
        if (type == TimeExpressionType.FIXED_RATE.getV()) {
            return JobSpec.TYPE_FIXED;
        }
        if (type == TimeExpressionType.FIXED_DELAY.getV()) {
            return JobSpec.TYPE_DELAY;
        }
        return JobSpec.TYPE_NONE;
    }

    /**
     * 按分组与关键字查询任务。
     *
     * @param group   分组，空列全部
     * @param keyword 关键字，空不加条件
     * @return 任务定义列表
     */
    private List<JobInfoDTO> queryJobs(String group, String keyword) {
        JobInfoQuery query = new JobInfoQuery();
        if (group != null && !group.isBlank()) {
            query.setTagEq(group.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            query.setJobNameLike(keyword.trim());
        }
        List<JobInfoDTO> rows = require(client.queryJob(query), "查询任务列表");
        return rows == null ? Collections.emptyList() : rows;
    }

    /**
     * 状态过滤（基座口径：0-停止 1-运行）。
     *
     * @param dto    任务定义
     * @param status 期望状态，空不过滤
     * @return 命中返回 true
     */
    private static boolean matchStatus(JobInfoDTO dto, Integer status) {
        if (status == null) {
            return true;
        }
        boolean enabled = dto.getStatus() != null && dto.getStatus() == 1;
        return enabled == (status == 1);
    }

    /**
     * 任务类型过滤（SCHEDULED-默认调度 / DISPATCH-手动派发）。
     *
     * <p>口径与 {@code JobRuntimeVO#taskTypeOf}、{@code MybatisJobRepository} 完全一致：
     * {@code scheduleType=NONE} 且未启用才算派发任务；其余（含启用的 NONE 行）都算调度任务。</p>
     *
     * @param runtime  运行态
     * @param taskType 期望类型，空不过滤
     * @return 命中返回 true
     */
    private static boolean matchTaskType(JobRuntime runtime, String taskType) {
        if (taskType == null || taskType.isBlank()) {
            return true;
        }
        boolean noSchedule = JobSpec.TYPE_NONE.equalsIgnoreCase(safe(runtime.getScheduleType()));
        boolean dispatch = noSchedule && !runtime.isEnabled();
        return "DISPATCH".equalsIgnoreCase(taskType.trim()) == dispatch;
    }

    /**
     * PowerJob 任务定义 → 基座运行态。
     *
     * @param dto 任务定义
     * @return 运行态
     */
    private JobRuntime toRuntime(JobInfoDTO dto) {
        JobRuntime runtime = new JobRuntime();
        runtime.setJobKey(dto.getJobName());
        runtime.setJobName(dto.getJobName());
        runtime.setDesc(dto.getJobDescription());
        runtime.setGroup(dto.getTag() == null || dto.getTag().isBlank() ? DEFAULT_GROUP : dto.getTag());
        runtime.setScheduleType(fromTimeExpressionType(dto.getTimeExpressionType()));
        runtime.setScheduleTime(dto.getTimeExpression());
        runtime.setEnabled(dto.getStatus() != null && dto.getStatus() == 1);
        runtime.setExecuteParam(dto.getJobParams());
        runtime.setDispatchMode(JobSpec.DISPATCH_LOCAL);
        runtime.setFailRetry(dto.getInstanceRetryNum());
        runtime.setExecuteTimeout(dto.getInstanceTimeLimit() == null || dto.getInstanceTimeLimit() <= 0
                ? null : (int) (dto.getInstanceTimeLimit() / 1000L));
        runtime.setConcurrentPolicy(dto.getMaxInstanceNum() != null && dto.getMaxInstanceNum() > 1
                ? JobSpec.CONCURRENT_ALLOW : JobSpec.CONCURRENT_SKIP);
        runtime.setGlueType(JobSpec.GLUE_BEAN);
        runtime.setLastFireMs(dto.getGmtModified() == null ? 0L : dto.getGmtModified().getTime());
        runtime.setNextFireMs(dto.getNextTriggerTime() == null ? -1L : dto.getNextTriggerTime());
        runtime.setHandlerRegistered(true);
        return runtime;
    }

    /**
     * 按任务名回查 PowerJob jobId。
     *
     * @param jobKey 任务键（即 jobName）
     * @return jobId，未登记返回 null
     */
    private Long findJobId(String jobKey) {
        Long cached = jobIdCache.get(jobKey);
        if (cached != null) {
            return cached;
        }
        JobInfoQuery query = new JobInfoQuery();
        query.setJobNameEq(jobKey);
        List<JobInfoDTO> rows = require(client.queryJob(query), "按名回查任务 " + jobKey);
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        Long id = rows.get(0).getId();
        if (id != null) {
            jobIdCache.put(jobKey, id);
        }
        return id;
    }

    /**
     * 取任务 jobId，未登记即报错（调用方不期望静默成功）。
     *
     * @param jobKey 任务键
     * @return jobId
     */
    private Long requireId(String jobKey) {
        String key = requireJobKey(jobKey);
        Long id = findJobId(key);
        if (id == null) {
            throw new IllegalStateException("PowerJob 中不存在任务: " + key);
        }
        return id;
    }

    /**
     * 校验任务键非空。
     *
     * @param jobKey 任务键
     * @return 去空白后的任务键
     */
    private static String requireJobKey(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) {
            throw new IllegalArgumentException("任务键不能为空");
        }
        return jobKey.trim();
    }

    /**
     * 解包 PowerJob 响应，失败抛可读异常。
     *
     * @param result 响应
     * @param action 动作描述
     * @param <T>    数据类型
     * @return 数据
     */
    private static <T> T require(ResultDTO<T> result, String action) {
        if (result == null) {
            throw new IllegalStateException(action + "失败: PowerJob 无响应");
        }
        if (!result.isSuccess()) {
            throw new IllegalStateException(action + "失败: " + result.getMessage());
        }
        return result.getData();
    }

    /**
     * 分组归一。
     *
     * @param group 分组
     * @return 非空分组
     */
    private static String groupOf(String group) {
        return group == null || group.isBlank() ? DEFAULT_GROUP : group.trim();
    }

    /**
     * 空安全字符串。
     *
     * @param value 原值
     * @return 去空白字符串，null 返回空串
     */
    private static String safe(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

}
