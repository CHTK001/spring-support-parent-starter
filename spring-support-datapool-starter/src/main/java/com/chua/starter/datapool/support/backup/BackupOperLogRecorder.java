package com.chua.starter.datapool.support.backup;

import com.chua.spring.support.utils.RequestUtils;
import com.chua.starter.common.support.logger.OperatorResolver;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
import com.chua.starter.datapool.support.entity.MsDatasource;
import com.chua.starter.datapool.support.entity.MsDatasourceOperLog;
import com.chua.starter.datapool.support.mapper.MsDatasourceMapper;
import com.chua.starter.datapool.support.service.DatasourceOperLogService;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 备份中心操作日志的异步写入器。
 *
 * <p><strong>为什么不复用 {@code DatasourceOperLogListener}</strong>：那条链路靠
 * {@code @SysLog} 切面在<em>请求结束</em>时采集，而备份/恢复是后台任务——请求早已返回
 * 202 受理，成败要等任务跑完才知道；队列里的备份甚至没有对应的 HTTP 请求。
 * 这里把「谁、从哪来、动了哪个数据源」在触发时捕获，在任务收口时补齐结果，再落到
 * {@link DatasourceOperLogService#record}，两条链路共用同一张
 * {@code datasource_oper_log} 与同一套查询接口。</p>
 *
 * <p><strong>为什么必须异步</strong>：收口发生在备份工作线程（队列任务还在定时扫描线程），
 * 同步 INSERT 会让「备份结束」多等一次数据库写入，慢库上直接拖慢任务收口。这里用
 * 单线程守护池串行落库：操作日志是留痕，丢一条不能影响备份结果，因此池满时只告警丢弃，
 * 不阻塞调用方、也不无限堆积把内存吃满。</p>
 *
 * <p><strong>默认主数据源用 {@code datasource_id = 0}</strong>：日志表的主键列非空，而
 * 「宿主默认主库」并不是数据源中心的一行，没有真实 ID。0 是稳定哨兵值，名称固定
 * 「默认主数据源」，不冒充任何真实数据源；按数据源分页查询时它不会混进任何真实数据源的时间线。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BackupOperLogRecorder {

    /**
     * 默认主数据源在操作日志里的占位 ID。
     */
    public static final long DEFAULT_DATASOURCE_ID = 0L;

    /**
     * 默认主数据源在操作日志里的显示名。
     */
    public static final String DEFAULT_DATASOURCE_NAME = "默认主数据源";

    /**
     * 待落库日志的队列上限。
     *
     * <p>备份操作频率低（一次任务一行日志），1024 足以吸收批量重试之类的突发；
     * 溢出说明落库线程已被数据库拖住，丢弃并告警比无限堆积更安全。</p>
     */
    private static final int QUEUE_CAPACITY = 1024;

    /**
     * 操作日志写入服务（与 {@code @SysLog} 监听器共用同一条写入口）。
     */
    private final DatasourceOperLogService operLogService;

    /**
     * 数据源台账（冗余一份数据源名称，数据源改名后历史日志仍可读）。
     */
    private final MsDatasourceMapper datasourceMapper;

    /**
     * 当前登录用户契约；未装配鉴权时取不到操作人，按留空处理。
     */
    private final ObjectProvider<AuthService> authServiceProvider;

    /**
     * 日志落库线程：单线程保证同一时刻只有一条 INSERT，守护线程不阻塞 JVM 退出。
     */
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(QUEUE_CAPACITY),
            runnable -> {
                Thread thread = new Thread(runnable, "backup-oper-log-writer");
                thread.setDaemon(true);
                return thread;
            });

    /**
     * 触发时刻的调用方身份。
     *
     * <p>备份在后台线程完成，那时 {@code RequestContextHolder} 已经拿不到请求，
     * 所以操作人、来源 IP、请求地址必须在触发线程上先捕获，再随任务一起带到收口点。</p>
     *
     * @param operator   操作人（用户名优先，取不到回落用户 ID；无鉴权时为 null）
     * @param clientIp   客户端 IP（无请求上下文时为 null）
     * @param requestUrl 触发请求地址（队列等无请求场景为 null）
     */
    public record OperLogContext(String operator, String clientIp, String requestUrl) {
    }

    /**
     * 一条待落库的备份操作日志。
     *
     * @param context      触发时刻的调用方身份（可为 null，表示无请求上下文）
     * @param datasourceId 数据源 ID（null 表示宿主默认主数据源）
     * @param action       操作码（{@code BACKUP} / {@code RESTORE} / {@code RESTORE_PREFLIGHT}）
     * @param actionName   操作中文名
     * @param target       操作对象（库名/脚本名）
     * @param detail       补充说明（范围、产物、错误等）
     * @param success      1 成功 / 0 失败 / null 未判定
     * @param costMs       耗时（毫秒）
     */
    public record OperLogEntry(OperLogContext context, Long datasourceId, String action,
                               String actionName, String target, String detail,
                               Integer success, Long costMs) {
    }

    /**
     * 捕获当前请求的调用方身份。
     *
     * <p>必须在请求线程调用（控制器/服务入口）。后台线程调用时各字段为 null，
     * 表示「没有请求上下文」，不是采集失败。</p>
     *
     * @return 调用方身份
     */
    public OperLogContext capture() {
        String operator = null;
        try {
            // 与 @SysLog 切面共用同一份解析：网关头/会话 → 请求令牌。
            // LinkageError 一并吞掉：宿主 lib 里可能装的是不含该类旧版 logger jar，
            // 缺类只能让操作人留空，绝不能让备份因为你少一个类而失败。
            operator = OperatorResolver.username();
            if (operator == null) {
                operator = OperatorResolver.userId();
            }
        } catch (RuntimeException | LinkageError e) {
            log.debug("[backup-oper-log] 解析当前操作人失败: {}", e.toString());
        }
        if (operator == null) {
            try {
                AuthService authService = authServiceProvider.getIfAvailable();
                CurrentUser user = authService == null ? null : authService.getCurrentUser();
                if (user != null) {
                    operator = user.getUsername() != null && !user.getUsername().isBlank()
                            ? user.getUsername() : user.getUserId();
                }
            } catch (RuntimeException e) {
                log.debug("[backup-oper-log] 读取当前用户失败: {}", e.getMessage());
            }
        }
        HttpServletRequest request = null;
        try {
            request = RequestUtils.getRequest();
        } catch (RuntimeException e) {
            log.debug("[backup-oper-log] 读取当前请求失败: {}", e.getMessage());
        }
        return new OperLogContext(operator,
                request == null ? null : RequestUtils.getIpAddress(request),
                request == null ? null : RequestUtils.getUrl(request));
    }

    /**
     * 异步写一条备份操作日志。
     *
     * <p>调用方（备份服务/队列）不需要处理任何异常：写日志失败只降级为一条 warn，
     * 不能把已经成功的备份变成一次失败，也不能因为日志队列满是把任务卡住。</p>
     *
     * @param entry 日志内容
     */
    public void record(OperLogEntry entry) {
        if (entry == null) {
            return;
        }
        try {
            executor.execute(() -> write(entry));
        } catch (RejectedExecutionException e) {
            log.warn("[backup-oper-log] 落库队列已满，丢弃日志 action={} datasourceId={}",
                    entry.action(), entry.datasourceId());
        }
    }

    /**
     * 真正落库：补齐数据源名称与创建时间后交给统一写入口。
     *
     * @param entry 日志内容
     */
    private void write(OperLogEntry entry) {
        try {
            long datasourceId = entry.datasourceId() == null ? DEFAULT_DATASOURCE_ID : entry.datasourceId();
            MsDatasourceOperLog row = new MsDatasourceOperLog();
            row.setDatasourceId(datasourceId);
            row.setDatasourceName(resolveName(datasourceId));
            row.setAction(entry.action());
            row.setActionName(entry.actionName());
            row.setTarget(entry.target());
            row.setDetail(entry.detail());
            row.setSuccess(entry.success());
            row.setCostMs(entry.costMs());
            OperLogContext context = entry.context();
            if (context != null) {
                row.setOperator(context.operator());
                row.setClientIp(context.clientIp());
                row.setRequestUrl(context.requestUrl());
            }
            row.setCreateTime(LocalDateTime.now());
            operLogService.record(row);
        } catch (RuntimeException e) {
            // 留痕失败不影响备份结果：表结构异常、库不可写等问题在这里只留 warn
            log.warn("[backup-oper-log] 写备份操作日志失败 action={} reason={}",
                    entry.action(), e.getMessage());
        }
    }

    /**
     * 解析数据源名称（冗余列）。
     *
     * <p>数据源被删除后查不到，名称留空而不是写「未知」：历史日志里
     * 「已删除」和「当时叫什么」只能保其一，取仍能查到的那个。</p>
     *
     * @param datasourceId 数据源 ID
     * @return 数据源名称
     */
    private String resolveName(long datasourceId) {
        if (datasourceId == DEFAULT_DATASOURCE_ID) {
            return DEFAULT_DATASOURCE_NAME;
        }
        try {
            MsDatasource row = datasourceMapper.selectById(datasourceId);
            return row == null || row.getDatasourceName() == null ? "" : row.getDatasourceName();
        } catch (RuntimeException e) {
            log.debug("[backup-oper-log] 查询数据源名称失败 datasourceId={}", datasourceId);
            return "";
        }
    }

    /**
     * 关闭落库线程并丢弃未写出的日志。
     */
    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }
}
