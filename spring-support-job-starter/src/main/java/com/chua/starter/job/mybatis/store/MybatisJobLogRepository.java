package com.chua.starter.job.mybatis.store;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chua.common.support.lang.code.PageResult;
import com.chua.starter.job.support.log.JobLogDurationStats;
import com.chua.starter.job.support.log.JobLogFailureTop;
import com.chua.starter.job.support.log.JobLogQuery;
import com.chua.starter.job.support.log.JobLogRecord;
import com.chua.starter.job.support.log.JobLogRepository;
import com.chua.starter.job.support.log.JobLogTrendPoint;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import com.chua.common.support.utils.CollectionUtils;

/**
 * MyBatis-Plus 版 {@link JobLogRepository}, 从 {@code sys_job_log} 读执行日志。
 *
 * <p>{@code sys_job_log} 没有逻辑删除外的可见性约定, 查询一律带 {@code sys_job_log_is_deleted=0};
 * 清理是物理删除, 日志表只增不改, 留着没有回收价值。</p>
 *
 * @since 4.0.0.42
 * @author CH
 */
@Slf4j
@RequiredArgsConstructor
public class MybatisJobLogRepository implements JobLogRepository {

    /**
     * 一天的毫秒数
     */
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    /**
     * 单页最大条数, 防止页面把整张日志表拉回去
     */
    private static final int MAX_PAGE_SIZE = 500;

    /**
     * 按台账任务名反查时最多带回的编号数, 关键字太短时不至于把整张日志表 OR 进去
     */
    private static final int LEDGER_HIT_LIMIT = 200;

    /**
     * 失败 TopN 的条数上限, 防止一个离谱的 limit 把聚合结果拉爆
     */
    private static final int FAILURE_TOP_LIMIT = 50;

    /**
     * 日志映射器
     */
    private final JobLogMapper jobLogMapper;

    /**
     * 任务台账映射器, 用于「按台账里的任务名搜日志」; 缺失时关键字只命中日志自身列
     */
    private final JobMapper jobMapper;

    @Override
    public PageResult<JobLogRecord> page(JobLogQuery query) {
        JobLogQuery condition = query == null ? new JobLogQuery() : query;
        int pageNum = condition.getPageNum() == null || condition.getPageNum() < 1 ? 1 : condition.getPageNum();
        int pageSize = normalizePageSize(condition.getPageSize());
        Page<JobLogEntity> page = new Page<>(pageNum, pageSize);
        // 排序挂在分页对象上, 不放进条件包装器: 包装器里的 ORDER BY 会被 MyBatis-Plus
        // 原样带进自动生成的 count 语句, 让 count 也背上排序 —— 部分数据库对此直接报错,
        // 且属于无谓开销(count 不需要顺序)。放在分页对象上只影响数据页查询。
        page.addOrder(OrderItem.desc("sys_job_log_trigger_time"), OrderItem.desc("sys_job_log_id"));
        IPage<JobLogEntity> result = jobLogMapper.selectPage(page, filter(condition));
        List<JobLogRecord> rows = new ArrayList<>();
        if (result.getRecords() != null) {
            for (JobLogEntity entity : result.getRecords()) {
                rows.add(toRecord(entity));
            }
        }
        return PageResult.<JobLogRecord>builder()
                .pageNo((int) result.getCurrent())
                .pageSize((int) result.getSize())
                .totalPages((int) result.getPages())
                .total(result.getTotal())
                .data(rows)
                .build();
    }

    @Override
    public long count(JobLogQuery query) {
        Long counted = jobLogMapper.selectCount(filter(query == null ? new JobLogQuery() : query));
        return counted == null ? 0L : counted;
    }

    @Override
    public int cleanup(int retentionDays) {
        LambdaQueryWrapper<JobLogEntity> wrapper = Wrappers.<JobLogEntity>lambdaQuery()
                .gt(JobLogEntity::getSysJobLogId, 0L);
        if (retentionDays > 0) {
            wrapper.lt(JobLogEntity::getSysJobLogTriggerTime,
                    new Date(System.currentTimeMillis() - retentionDays * DAY_MS));
        }
        int deleted = jobLogMapper.delete(wrapper);
        log.info("[job] 执行日志已清理 retentionDays={} deleted={}", retentionDays, deleted);
        return deleted;
    }

    @Override
    public List<JobLogRecord> latestByJobKeys(Collection<String> jobKeys) {
        if (CollectionUtils.isEmpty(jobKeys)) {
            return List.of();
        }
        List<String> keys = jobKeys.stream().filter(key -> key != null && !key.isBlank()).distinct().toList();
        if (keys.isEmpty()) {
            return List.of();
        }
        try {
            // 第一段: 每个任务键只取最新一条日志的主键。聚合列用原生列名包装器,
            // lambda 包装器表达不了 MAX + GROUP BY; 触发键与主键都以台账口径写入, 无歧义。
            QueryWrapper<JobLogEntity> latest = new QueryWrapper<JobLogEntity>()
                    .select("MAX(sys_job_log_id)")
                    .eq("sys_job_log_is_deleted", 0)
                    .in("sys_job_log_trigger_bean", keys)
                    .groupBy("sys_job_log_trigger_bean");
            List<Object> latestIds = jobLogMapper.selectObjs(latest);
            if (CollectionUtils.isEmpty(latestIds)) {
                return List.of();
            }
            List<Long> ids = latestIds.stream()
                    .filter(Objects::nonNull)
                    .map(id -> Long.valueOf(String.valueOf(id)))
                    .toList();
            if (ids.isEmpty()) {
                return List.of();
            }
            // 第二段: 按主键取回整行并转读取记录; 触发时刻倒序, 让「最近一次」的语义直观可见。
            List<JobLogEntity> entities = jobLogMapper.selectBatchIds(ids);
            List<JobLogRecord> rows = new ArrayList<>();
            if (entities != null) {
                for (JobLogEntity entity : entities) {
                    rows.add(toRecord(entity));
                }
            }
            rows.sort(Comparator.comparing(JobLogRecord::triggerTimeMs,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            return rows;
        } catch (Throwable ex) {
            log.warn("[job] 批量取任务最近日志失败 keys={} cause={}", keys.size(), ex.getMessage());
            return List.of();
        }
    }

    @Override
    public List<JobLogTrendPoint> hourlyTrend(JobLogQuery condition) {
        JobLogQuery cond = condition == null ? new JobLogQuery() : condition;
        try {
            // 桶起点用 UNIX_TIMESTAMP 换算成 epoch 秒再取整, 与 JDBC 读出的毫秒时刻同基准,
            // 前端拿到的桶起点可直接当毫秒时间戳格式化 (UNIX_TIMESTAMP 为 MySQL 方言,
            // 换数据库部署时这里会失败并降级为空, 不拖垮页面其余面板)。
            QueryWrapper<JobLogEntity> wrapper = aggregateCondition(cond)
                    .select("FLOOR(UNIX_TIMESTAMP(sys_job_log_trigger_time) / 3600) * 3600 AS bucket_start",
                            "COUNT(*) AS cnt_total",
                            "SUM(CASE WHEN sys_job_log_execute_code = 'SUCCESS' THEN 1 ELSE 0 END) AS cnt_success",
                            "SUM(CASE WHEN sys_job_log_execute_code = 'FAILURE' THEN 1 ELSE 0 END) AS cnt_failure",
                            "SUM(CASE WHEN sys_job_log_execute_code = 'SKIPPED' THEN 1 ELSE 0 END) AS cnt_skipped")
                    .groupBy("bucket_start")
                    .orderByAsc("bucket_start");
            List<Map<String, Object>> rows = jobLogMapper.selectMaps(wrapper);
            if (CollectionUtils.isEmpty(rows)) {
                return List.of();
            }
            List<JobLogTrendPoint> points = new ArrayList<>(rows.size());
            for (Map<String, Object> row : rows) {
                Object bucket = row.get("bucket_start");
                if (bucket == null) {
                    continue;
                }
                points.add(new JobLogTrendPoint(asLong(bucket) * 1000L,
                        asLong(row.get("cnt_total")),
                        asLong(row.get("cnt_success")),
                        asLong(row.get("cnt_failure")),
                        asLong(row.get("cnt_skipped"))));
            }
            return points;
        } catch (Throwable ex) {
            log.warn("[job] 小时趋势聚合失败 cause={}", ex.getMessage());
            return List.of();
        }
    }

    @Override
    public List<JobLogFailureTop> failureTop(JobLogQuery condition, int limit) {
        JobLogQuery cond = condition == null ? new JobLogQuery() : condition;
        int topN = Math.max(1, Math.min(limit, FAILURE_TOP_LIMIT));
        try {
            // 失败次数相同时按最近失败时刻倒序: 两个任务都失败 3 次, 刚坏的那个更要紧。
            QueryWrapper<JobLogEntity> wrapper = aggregateCondition(cond)
                    .select("sys_job_log_trigger_bean AS job_key",
                            "COUNT(*) AS fail_count",
                            "MAX(sys_job_log_trigger_time) AS last_failure_time")
                    .eq("sys_job_log_execute_code", "FAILURE")
                    .groupBy("sys_job_log_trigger_bean")
                    .orderByDesc("fail_count", "last_failure_time")
                    .last("LIMIT " + topN);
            List<Map<String, Object>> rows = jobLogMapper.selectMaps(wrapper);
            if (CollectionUtils.isEmpty(rows)) {
                return List.of();
            }
            List<JobLogFailureTop> tops = new ArrayList<>(rows.size());
            for (Map<String, Object> row : rows) {
                Object key = row.get("job_key");
                if (key == null || String.valueOf(key).isBlank()) {
                    continue;
                }
                tops.add(new JobLogFailureTop(String.valueOf(key),
                        asLong(row.get("fail_count")),
                        asTimeMillis(row.get("last_failure_time"))));
            }
            return tops;
        } catch (Throwable ex) {
            log.warn("[job] 失败 TopN 聚合失败 cause={}", ex.getMessage());
            return List.of();
        }
    }

    @Override
    public JobLogDurationStats durationStats(JobLogQuery condition) {
        JobLogQuery cond = condition == null ? new JobLogQuery() : condition;
        try {
            // 平均 / 最大只统计记录了耗时的行; cnt_cost 单独计数, 供 P95 定位分位点,
            // 避免用「含空耗时行的总数」去算偏移量把分位点推到样本之外。
            QueryWrapper<JobLogEntity> wrapper = aggregateCondition(cond)
                    .select("COUNT(*) AS cnt_total",
                            "COUNT(sys_job_log_cost) AS cnt_cost",
                            "AVG(sys_job_log_cost) AS avg_cost",
                            "MAX(sys_job_log_cost) AS max_cost");
            List<Map<String, Object>> rows = jobLogMapper.selectMaps(wrapper);
            long total = 0L;
            long costSamples = 0L;
            Double avg = null;
            Long max = null;
            if (CollectionUtils.isNotEmpty(rows)) {
                Map<String, Object> row = rows.get(0);
                total = asLong(row.get("cnt_total"));
                costSamples = asLong(row.get("cnt_cost"));
                avg = asDouble(row.get("avg_cost"));
                max = asLongOrNull(row.get("max_cost"));
            }
            return new JobLogDurationStats(total, avg, max, p95Cost(cond, costSamples));
        } catch (Throwable ex) {
            log.warn("[job] 耗时统计聚合失败 cause={}", ex.getMessage());
            return new JobLogDurationStats(0L, null, null, null);
        }
    }

    @Override
    public long cleanupPreview(int retentionDays) {
        // 与 cleanup(int) 同一套条件, 只把 delete 换成 count: 预览数必须等于真删数,
        // 否则确认框展示的「将删除 N 条」就是假的。
        LambdaQueryWrapper<JobLogEntity> wrapper = Wrappers.<JobLogEntity>lambdaQuery()
                .gt(JobLogEntity::getSysJobLogId, 0L);
        if (retentionDays > 0) {
            wrapper.lt(JobLogEntity::getSysJobLogTriggerTime,
                    new Date(System.currentTimeMillis() - retentionDays * DAY_MS));
        }
        Long counted = jobLogMapper.selectCount(wrapper);
        return counted == null ? 0L : counted;
    }

    /**
     * 计算耗时 P95: 按耗时升序取第 offset 条 (0 基), offset = floor(0.95 * (样本数 - 1))。
     *
     * @param condition   查询条件
     * @param costSamples 记录了耗时的样本数
     * @return P95 耗时毫秒, 无样本时为 {@code null}
     */
    private Long p95Cost(JobLogQuery condition, long costSamples) {
        if (costSamples <= 0L) {
            return null;
        }
        int offset = (int) Math.floor(0.95D * (costSamples - 1));
        QueryWrapper<JobLogEntity> wrapper = aggregateCondition(condition)
                .select("sys_job_log_cost")
                .isNotNull("sys_job_log_cost")
                .orderByAsc("sys_job_log_cost")
                .last("LIMIT 1 OFFSET " + offset);
        List<Map<String, Object>> rows = jobLogMapper.selectMaps(wrapper);
        if (CollectionUtils.isEmpty(rows)) {
            return null;
        }
        return asLongOrNull(rows.get(0).get("sys_job_log_cost"));
    }

    /**
     * 构造聚合查询的公共条件: 未删除 + 时间窗 + 分组收敛。
     *
     * <p>分组口径与 {@link #filter(JobLogQuery)} 一致: {@code sys_job_log} 没有分组列,
     * 经 {@code sys_job_id} 回查台账; 分组查不到任务时用恒假条件收敛, 绝不退化成不过滤。</p>
     *
     * @param condition 查询条件
     * @return 条件包装器 (原生列名)
     */
    private QueryWrapper<JobLogEntity> aggregateCondition(JobLogQuery condition) {
        QueryWrapper<JobLogEntity> wrapper = new QueryWrapper<JobLogEntity>()
                .eq("sys_job_log_is_deleted", 0);
        if (condition.getStartTime() != null && condition.getStartTime() > 0L) {
            wrapper.ge("sys_job_log_trigger_time", new Date(condition.getStartTime()));
        }
        if (condition.getEndTime() != null && condition.getEndTime() > 0L) {
            wrapper.le("sys_job_log_trigger_time", new Date(condition.getEndTime()));
        }
        if (isNotBlank(condition.getTriggerType())) {
            wrapper.eq("sys_job_log_trigger_type", condition.getTriggerType().trim().toUpperCase());
        }
        if (isNotBlank(condition.getExecuteCode())) {
            wrapper.eq("sys_job_log_execute_code", condition.getExecuteCode().trim().toUpperCase());
        }
        if (isNotBlank(condition.getGroup())) {
            List<Long> jobIds = ledgerJobIdsByGroup(condition.getGroup().trim());
            if (jobIds.isEmpty()) {
                wrapper.eq("sys_job_log_id", -1L);
            } else {
                wrapper.in("sys_job_id", jobIds);
            }
        }
        return wrapper;
    }

    /**
     * 聚合结果转长整数 (兼容整数 / 小数 / 字符串形态的返回值)。
     *
     * @param value 聚合列取值
     * @return 长整数, 无法解析时为 0
     */
    private long asLong(Object value) {
        Long parsed = asLongOrNull(value);
        return parsed == null ? 0L : parsed;
    }

    /**
     * 聚合结果转可空长整数。
     *
     * @param value 聚合列取值
     * @return 长整数, 空值或无法解析时为 {@code null}
     */
    private Long asLongOrNull(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof Date date) {
            return date.getTime();
        }
        try {
            return new BigDecimal(String.valueOf(value)).longValue();
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 聚合结果转可空双精度 (平均耗时可能带小数)。
     *
     * @param value 聚合列取值
     * @return 双精度, 空值或无法解析时为 {@code null}
     */
    private Double asDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * 聚合结果转可空毫秒时刻 (MAX(时间列) 通常以 Timestamp 返回)。
     *
     * @param value 聚合列取值
     * @return 毫秒时刻, 空值或无法解析时为 {@code null}
     */
    private Long asTimeMillis(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Date date) {
            return date.getTime();
        }
        return asLongOrNull(value);
    }

    /**
     * 构造查询条件: 未删除 + 关键字/任务键/结果码/时间窗。
     *
     * <p>只放条件不放排序: 条件包装器里的 ORDER BY 会被 MyBatis-Plus 原样带进自动生成的
     * count 语句, 让 count 也背上排序 —— 部分数据库对此直接报错, 且属于无谓开销。
     * 排序统一挂在分页对象上, 见 {@link #page(JobLogQuery)}。</p>
     *
     * @param condition 查询条件
     * @return 条件包装器
     */
    private LambdaQueryWrapper<JobLogEntity> filter(JobLogQuery condition) {
        LambdaQueryWrapper<JobLogEntity> wrapper = Wrappers.<JobLogEntity>lambdaQuery()
                .eq(JobLogEntity::getSysJobLogIsDeleted, 0);
        if (isNotBlank(condition.getJobKey())) {
            String key = condition.getJobKey().trim();
            wrapper.and(w -> w.eq(JobLogEntity::getSysJobLogTriggerBean, key)
                    .or().eq(JobLogEntity::getSysJobNo, key));
        }
        if (isNotBlank(condition.getExecuteCode())) {
            wrapper.eq(JobLogEntity::getSysJobLogExecuteCode, condition.getExecuteCode().trim().toUpperCase());
        }
        if (isNotBlank(condition.getTriggerType())) {
            wrapper.eq(JobLogEntity::getSysJobLogTriggerType, condition.getTriggerType().trim().toUpperCase());
        }
        if (isNotBlank(condition.getGroup())) {
            // 按「作业归属分组」收敛, 而不是按日志产生节点过滤:
            // sys_job_log 没有分组列, 只能经 sys_job_id 回查台账的 sys_job_group;
            // 而 sys_job_log_node_id 记的是实际执行并落日志的那个节点, 远程作业在执行器上跑完时
            // 写的是执行器 nodeId, 调度中心按自己的 nodeId 过滤会把执行器上的失败全部漏掉。
            // 这里刻意不设 LIMIT: 分组内任务数不可预知, 截断会让日志"凭空少一段", 等于重演本次要修的失真。
            List<Long> jobIds = ledgerJobIdsByGroup(condition.getGroup().trim());
            if (jobIds.isEmpty()) {
                // 该分组查不到任何任务: 用恒假条件收敛。绝不能退化成「不过滤」,
                // 那等于把全库失败都算进概览, 正是本次要修的串味。
                wrapper.eq(JobLogEntity::getSysJobLogId, -1L);
            } else {
                wrapper.in(JobLogEntity::getSysJobId, jobIds);
            }
        }
        if (isNotBlank(condition.getKeyword())) {
            String keyword = condition.getKeyword().trim();
            List<String> ledgerJobNos = ledgerJobNosByName(keyword);
            wrapper.and(w -> w.like(JobLogEntity::getSysJobLogTriggerBean, keyword)
                    .or().like(JobLogEntity::getSysJobNo, keyword)
                    .or().like(JobLogEntity::getSysJobLogNodeId, keyword)
                    .or().like(JobLogEntity::getSysJobLogTriggerMsg, keyword)
                    // 页面「任务」列显示的是台账里的任务名，日志行只存编号，所以按名字搜要先回查台账
                    .or(!ledgerJobNos.isEmpty(),
                            x -> x.in(JobLogEntity::getSysJobNo, ledgerJobNos)));
        }
        if (condition.getStartTime() != null && condition.getStartTime() > 0L) {
            wrapper.ge(JobLogEntity::getSysJobLogTriggerTime, new Date(condition.getStartTime()));
        }
        if (condition.getEndTime() != null && condition.getEndTime() > 0L) {
            wrapper.le(JobLogEntity::getSysJobLogTriggerTime, new Date(condition.getEndTime()));
        }
        return wrapper;
    }

    /**
     * 按台账任务名反查任务编号。
     *
     * <p>日志行只落 Bean 名与任务编号，任务名留在台账上；页面把台账任务名渲染在「任务」列，
     * 用户照抄屏幕上那串字来搜，不回查台账就会搜空。</p>
     *
     * <p>只认未删除的台账行：已逻辑删除的任务名不该再把一批历史日志重新召回到搜索结果里，
     * 台账页看不到的名称，日志页也不该搜得到。</p>
     *
     * @param keyword 关键字
     * @return 命中的任务编号, 无台账映射器时返回空
     */
    private List<String> ledgerJobNosByName(String keyword) {
        if (jobMapper == null) {
            return List.of();
        }
        try {
            return jobMapper.selectList(Wrappers.<JobEntity>lambdaQuery()
                            .select(JobEntity::getSysJobNo)
                            .eq(JobEntity::getSysJobIsDeleted, 0)
                            .like(JobEntity::getSysJobName, keyword)
                            .last("LIMIT " + LEDGER_HIT_LIMIT))
                    .stream()
                    .map(JobEntity::getSysJobNo)
                    .filter(no -> no != null && !no.isBlank())
                    .distinct()
                    .toList();
        } catch (Throwable ex) {
            log.warn("[job] 按任务名反查台账失败 keyword={} cause={}", keyword, ex.getMessage());
            return List.of();
        }
    }

    /**
     * 按台账分组取任务主键集合。
     *
     * <p>{@code sys_job_log} 自身没有分组列, 日志查询要按分组收敛只能经 {@code sys_job_id}
     * 关联台账的 {@code sys_job_group}, 这里负责把分组翻译成主键集合。</p>
     *
     * <p>只认未删除的台账行, 与 {@link #ledgerJobNosByName(String)} 保持同一口径。</p>
     *
     * <p>刻意不设 {@code LIMIT}: 分组内任务数不可预知, 截断会让日志查询静默少返回一段,
     * 那与本次要修的「概览失真」是同一类错误, 不能用一个上限换另一个。</p>
     *
     * @param group 分组
     * @return 任务主键集合, 无台账映射器或查询失败时返回空
     */
    private List<Long> ledgerJobIdsByGroup(String group) {
        if (jobMapper == null) {
            return List.of();
        }
        try {
            return jobMapper.selectList(Wrappers.<JobEntity>lambdaQuery()
                            .select(JobEntity::getSysJobId)
                            .eq(JobEntity::getSysJobIsDeleted, 0)
                            .eq(JobEntity::getSysJobGroup, group))
                    .stream()
                    .map(JobEntity::getSysJobId)
                    .filter(id -> id != null)
                    .distinct()
                    .toList();
        } catch (Throwable ex) {
            log.warn("[job] 按分组反查台账失败 group={} cause={}", group, ex.getMessage());
            return List.of();
        }
    }

    /**
     * 实体转读取记录。
     *
     * @param entity 实体
     * @return 记录
     */
    private JobLogRecord toRecord(JobLogEntity entity) {
        BigDecimal cost = entity.getSysJobLogCost();
        Date triggerTime = entity.getSysJobLogTriggerTime();
        return new JobLogRecord(
                entity.getSysJobLogId() == null ? null : String.valueOf(entity.getSysJobLogId()),
                entity.getSysJobNo(),
                entity.getSysJobLogTriggerBean(),
                entity.getSysJobId() == null ? null : String.valueOf(entity.getSysJobId()),
                entity.getSysJobLogApp(),
                entity.getSysJobLogTriggerType(),
                entity.getSysJobLogTriggerCode(),
                entity.getSysJobLogExecuteCode(),
                cost == null ? null : cost.longValue(),
                entity.getSysJobLogTriggerMsg(),
                entity.getSysJobLogTriggerParam(),
                entity.getSysJobLogTriggerAddress(),
                entity.getSysJobLogNodeId(),
                entity.getSysJobLogFilePath(),
                triggerTime == null ? null : triggerTime.getTime());
    }

    /**
     * 规整每页条数。
     *
     * @param pageSize 请求条数
     * @return 实际条数
     */
    private int normalizePageSize(Integer pageSize) {
        if (pageSize == null || pageSize < 1) {
            return 10;
        }
        return Math.min(pageSize, MAX_PAGE_SIZE);
    }

    /**
     * 字符串是否非空。
     *
     * @param value 取值
     * @return 非空白返回 true
     */
    private boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }
}
