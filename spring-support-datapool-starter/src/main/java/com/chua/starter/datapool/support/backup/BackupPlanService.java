package com.chua.starter.datapool.support.backup;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.chua.common.support.lang.json.Json;
import com.chua.starter.datapool.support.entity.MsBackupPlan;
import com.chua.starter.datapool.support.mapper.MsBackupPlanMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 数据库备份计划服务。
 *
 * <p>计划只负责「到点往现有队列入队」：触发后调用 {@link BackupQueueService#enqueue}
 * 生成普通队列任务，执行、进度、重试与操作日志全部复用队列那一套，不另起执行引擎。
 * cron 为空表示仅手动触发；cron 非法在保存时直接拒绝，不落脏计划。</p>
 *
 * @author CH
 * @since 2026/12/15
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BackupPlanService {

    private final MsBackupPlanMapper planMapper;

    private final BackupQueueService queueService;

    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    /**
     * 计划保存入参。
     *
     * @param name        计划名称（必填）
     * @param datasourceId 目标数据源 ID（空=宿主默认库）
     * @param tables      选表（空=全部）
     * @param includeData 是否导出数据
     * @param resumeMode  中断恢复策略：RESUME / RESTART
     * @param cron        Spring 6 段 cron（空表示仅手动触发）
     * @param enabled     是否启用
     */
    public record PlanInput(String name, Long datasourceId, List<String> tables, Boolean includeData,
                            String resumeMode, String cron, Boolean enabled) {
    }

    /**
     * 计划列表（按创建时间降序）。
     *
     * @return 全部计划
     */
    public List<MsBackupPlan> list() {
        return planMapper.selectList(Wrappers.<MsBackupPlan>lambdaQuery()
                .orderByDesc(MsBackupPlan::getId));
    }

    /**
     * 新增或更新计划，并按当前时间与 cron 算出下次运行时间回写。
     *
     * @param id    计划 ID（为空表示新增）
     * @param input 计划入参
     * @return 落库后的计划
     */
    public MsBackupPlan save(Long id, PlanInput input) {
        if (input == null || input.name() == null || input.name().isBlank()) {
            throw new IllegalArgumentException("计划名称不能为空");
        }
        String cron = input.cron() == null ? null : input.cron().trim();
        if (cron != null && !cron.isBlank()) {
            try {
                CronExpression.parse(cron);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("cron 表达式不合法: " + e.getMessage(), e);
            }
        } else {
            cron = null;
        }
        String resume = "RESTART".equalsIgnoreCase(input.resumeMode()) ? "RESTART" : "RESUME";
        List<String> tables = input.tables() == null ? List.of() : input.tables().stream()
                .filter(t -> t != null && !t.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        MsBackupPlan plan = id == null ? new MsBackupPlan() : planMapper.selectById(id);
        if (plan == null) {
            plan = new MsBackupPlan();
        }
        plan.setPlanName(input.name().trim());
        plan.setPlanDatasourceId(input.datasourceId());
        plan.setPlanTables(tables.isEmpty() ? null : Json.toJson(tables));
        plan.setPlanIncludeData(Boolean.FALSE.equals(input.includeData()) ? 0 : 1);
        plan.setPlanResumeMode(resume);
        plan.setPlanCron(cron);
        plan.setPlanEnabled(Boolean.FALSE.equals(input.enabled()) ? 0 : 1);
        plan.setPlanNextRunAt(nextAfter(cron, plan.getPlanEnabled()));
        if (plan.getId() == null) {
            plan.setCreateTime(LocalDateTime.now());
            plan.setUpdateTime(LocalDateTime.now());
            planMapper.insert(plan);
        } else {
            plan.setUpdateTime(LocalDateTime.now());
            planMapper.updateById(plan);
        }
        return plan;
    }

    /**
     * 删除计划（只删计划定义，不动已入队任务与历史记录）。
     *
     * @param id 计划 ID
     * @return 是否受理
     */
    public boolean delete(Long id) {
        return id != null && planMapper.deleteById(id) > 0;
    }

    /**
     * 启停计划；启用时按 cron 重算下次运行时间，停用时清空下次时间。
     *
     * @param id      计划 ID
     * @param enabled 是否启用
     * @return 是否受理
     */
    public boolean setEnabled(Long id, boolean enabled) {
        MsBackupPlan plan = id == null ? null : planMapper.selectById(id);
        if (plan == null) {
            return false;
        }
        plan.setPlanEnabled(enabled ? 1 : 0);
        plan.setPlanNextRunAt(enabled ? nextAfter(plan.getPlanCron(), 1) : null);
        plan.setUpdateTime(LocalDateTime.now());
        planMapper.updateById(plan);
        return true;
    }

    /**
     * 手动触发一次：往现有队列入队一个任务，并回写最近任务 ID 与时间。
     * 触发不要求计划启用（停用计划也可手动跑一次），但必须存在。
     *
     * @param id 计划 ID
     * @return 新生成的队列任务 ID
     */
    public Long triggerNow(Long id) {
        MsBackupPlan plan = requirePlan(id);
        Long taskId = enqueuePlan(plan);
        plan.setPlanLastTaskId(taskId);
        plan.setPlanLastRunAt(LocalDateTime.now());
        plan.setUpdateTime(LocalDateTime.now());
        planMapper.updateById(plan);
        return taskId;
    }

    /**
     * 定时扫描：到点的启用计划逐个入队，并回写下次运行时间。
     *
     * <p>间隔与队列扫描同周期（30 秒），但只挑 {@code plan_next_run_at <= now} 的计划；
     * 入队失败只告警并把下次时间顺延一个周期，避免坏计划每轮刷屏。</p>
     *
     * <p><b>多实例安全</b>：多实例共用同一张计划表时，每个实例的 {@code @Scheduled} 都会扫到
     * 同一批到点计划。这里先用 {@code plan_next_run_at} 做一次条件更新（CAS）抢占——只有
     * 「更新到 1 行」的实例才入队，其余实例看到值已变即跳过，因此同一到点时刻只会产生一个
     * 队列任务，不需要额外引入选主或分布式锁。</p>
     */
    @Scheduled(fixedDelayString = "${plugin.backup.queue.interval-ms:30000}")
    public void tickPlans() {
        try {
            LocalDateTime now = LocalDateTime.now();
            List<MsBackupPlan> due = planMapper.selectList(Wrappers.<MsBackupPlan>lambdaQuery()
                    .eq(MsBackupPlan::getPlanEnabled, 1)
                    .isNotNull(MsBackupPlan::getPlanNextRunAt)
                    .le(MsBackupPlan::getPlanNextRunAt, now)
                    .orderByAsc(MsBackupPlan::getId)
                    .last("LIMIT 20"));
            for (MsBackupPlan plan : due) {
                LocalDateTime claimedFrom = plan.getPlanNextRunAt();
                LocalDateTime nextRunAt = nextAfter(plan.getPlanCron(), 1);
                int claimed = planMapper.update(null, Wrappers.<MsBackupPlan>lambdaUpdate()
                        .eq(MsBackupPlan::getId, plan.getId())
                        .eq(MsBackupPlan::getPlanEnabled, 1)
                        .eq(MsBackupPlan::getPlanNextRunAt, claimedFrom)
                        .set(MsBackupPlan::getPlanNextRunAt, nextRunAt)
                        .set(MsBackupPlan::getUpdateTime, now));
                if (claimed == 0) {
                    log.debug("[backup-plan] 计划 #{} 已被其它实例领取，本实例跳过", plan.getId());
                    continue;
                }
                try {
                    Long taskId = enqueuePlan(plan);
                    planMapper.update(null, Wrappers.<MsBackupPlan>lambdaUpdate()
                            .eq(MsBackupPlan::getId, plan.getId())
                            .set(MsBackupPlan::getPlanLastTaskId, taskId)
                            .set(MsBackupPlan::getPlanLastRunAt, now)
                            .set(MsBackupPlan::getUpdateTime, now));
                } catch (Exception e) {
                    log.warn("[backup-plan] 计划 #{} 到点入队失败: {}", plan.getId(), e.getMessage());
                    planMapper.update(null, Wrappers.<MsBackupPlan>lambdaUpdate()
                            .eq(MsBackupPlan::getId, plan.getId())
                            .set(MsBackupPlan::getPlanNextRunAt, now.plusMinutes(5))
                            .set(MsBackupPlan::getUpdateTime, now));
                }
            }
        } catch (Exception e) {
            log.warn("[backup-plan] 计划扫描失败: {}", e.getMessage());
        }
    }

    /**
     * 把计划参数转成备份请求并入队（手动触发与定时共用同一入口）。
     *
     * @param plan 计划
     * @return 队列任务 ID
     */
    private Long enqueuePlan(MsBackupPlan plan) {
        List<String> tables = readTables(plan.getPlanTables());
        boolean includeData = plan.getPlanIncludeData() == null || plan.getPlanIncludeData() == 1;
        String scope = (plan.getPlanTables() != null && !plan.getPlanTables().isBlank() && !tables.isEmpty())
                ? "table" : "database";
        DatabaseBackupService.BackupRequest request = new DatabaseBackupService.BackupRequest(
                plan.getPlanDatasourceId(), tables, includeData, scope, "auto");
        return queueService.enqueue(request,
                "RESTART".equalsIgnoreCase(plan.getPlanResumeMode()) ? "RESTART" : "RESUME").getId();
    }

    private MsBackupPlan requirePlan(Long id) {
        MsBackupPlan plan = id == null ? null : planMapper.selectById(id);
        if (plan == null) {
            throw new IllegalArgumentException("备份计划不存在: " + id);
        }
        return plan;
    }

    /**
     * 按 cron 算下次运行时间；无 cron 或已停用时为 null（仅手动触发）。
     *
     * @param cron    cron 表达式（可空）
     * @param enabled 是否启用（1 启用）
     * @return 下次时间或 null
     */
    private static LocalDateTime nextAfter(String cron, Integer enabled) {
        if (cron == null || cron.isBlank() || (enabled != null && enabled == 0)) {
            return null;
        }
        try {
            return CronExpression.parse(cron).next(LocalDateTime.now());
        } catch (Exception e) {
            return null;
        }
    }

    private List<String> readTables(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            java.util.List<String> parsed = objectMapper.readValue(raw,
                    new com.fasterxml.jackson.core.type.TypeReference<java.util.List<String>>() {
                    });
            return parsed == null ? List.of() : parsed;
        } catch (Exception e) {
            return List.of();
        }
    }
}
