package com.chua.starter.scatter.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.scatter.Scatter;
import com.chua.common.support.scatter.ScatterServiceDiscovery;
import com.chua.common.support.scatter.discovery.AbstractScatterDiscovery;
import com.chua.starter.common.support.annotations.Permission;
import com.chua.starter.common.support.oauth.AuthService;
import com.chua.starter.common.support.oauth.CurrentUser;
import com.chua.starter.scatter.support.configuration.ScatterConfiguration.ScatterNodeSpec;
import com.chua.starter.scatter.support.event.ScatterMemberEventHistory;
import com.chua.starter.scatter.support.filter.SelfBalanceFilter;
import com.chua.starter.scatter.support.metrics.ScatterMetrics;
import com.chua.starter.scatter.support.properties.ScatterProperties;
import com.chua.starter.scatter.support.runtime.ScatterRuntimeState;
import com.chua.starter.scatter.support.runtime.ScatterSyncState;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;

/**
 * scatter 运行期控制端点（写操作）：排空 / 恢复、策略热切换、业务权重调整。
 *
 * <p>仅当 {@code plugin.scatter.management.enabled=true} 且 {@code plugin.scatter.management.write-enabled=true}
 * 时装配；缺省关闭，避免误触。所有写操作只作用于本进程实例，重启后回到配置值——
 * 不改配置文件、不跨宿主广播。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RestController
@RequestMapping("/scatter/admin")
@Permission(role = {"ADMIN"})
public class ScatterAdminController {

    /**
     * scatter 聚合入口。
     */
    private final Scatter scatter;

    /**
     * 节点规格。
     */
    private final ScatterNodeSpec spec;

    /**
     * scatter 配置。
     */
    private final ScatterProperties properties;

    /**
     * 运行期状态。
     */
    private final ScatterRuntimeState state;

    /**
     * 转发统计（指标重置端点用；可为 {@code null}）。
     */
    private final ScatterMetrics metrics;

    /**
     * 写端点鉴权（宿主提供 {@code AuthService} 时要求已认证；无宿主实现放行）。
     */
    private final AuthService authService;

    /**
     * 事件历史（admin 操作与成员事件同列）。
     */
    private final ScatterMemberEventHistory history;

    /**
     * 同步任务状态（manual sync 后台执行）。
     */
    private final ScatterSyncState syncState = new ScatterSyncState();

    /**
     * 同步执行器（单线程守护；手动同步的发现轮实际执行放这里，整体超时在受理侧用 Future.get 收口）。
     */
    private final ExecutorService syncExecutor = new java.util.concurrent.ThreadPoolExecutor(
            2, 2, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
            new java.util.concurrent.LinkedBlockingQueue<>(), runnable -> {
        Thread thread = new Thread(runnable, "scatter-admin-sync");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * Filter 提供器（取熔断重置；可为 {@code null}）。
     */
    private final org.springframework.beans.factory.ObjectProvider<SelfBalanceFilter> filterProvider;

    /**
     * 构造方法。
     *
     * @param scatter    scatter 聚合入口
     * @param spec       节点规格
     * @param properties scatter 配置
     * @param state      运行期状态
     */
    public ScatterAdminController(Scatter scatter, ScatterNodeSpec spec,
                                  ScatterProperties properties, ScatterRuntimeState state) {
        this(scatter, spec, properties, state, null, null, null, null);
    }

    /**
     * 构造方法（带转发统计）。
     *
     * @param scatter    scatter 聚合入口
     * @param spec       节点规格
     * @param properties scatter 配置
     * @param state      运行期状态
     * @param metrics    转发统计（可为 {@code null}）
     */
    public ScatterAdminController(Scatter scatter, ScatterNodeSpec spec,
                                  ScatterProperties properties, ScatterRuntimeState state,
                                  ScatterMetrics metrics) {
        this(scatter, spec, properties, state, metrics, null, null, null);
    }

    /**
     * 构造方法（全量）。
     *
     * @param scatter        scatter 聚合入口
     * @param spec           节点规格
     * @param properties     scatter 配置
     * @param state          运行期状态
     * @param metrics        转发统计（可为 {@code null}）
     * @param authService    鉴权服务（可为 {@code null}）
     * @param history        事件历史（可为 {@code null}）
     * @param filterProvider Filter 提供器（可为 {@code null}）
     */
    public ScatterAdminController(Scatter scatter, ScatterNodeSpec spec,
                                  ScatterProperties properties, ScatterRuntimeState state,
                                  ScatterMetrics metrics, AuthService authService,
                                  ScatterMemberEventHistory history,
                                  org.springframework.beans.factory.ObjectProvider<SelfBalanceFilter> filterProvider) {
        this.scatter = scatter;
        this.spec = spec;
        this.properties = properties;
        this.state = state;
        this.metrics = metrics;
        this.authService = authService;
        this.history = history;
        this.filterProvider = filterProvider;
    }

    /**
     * 当前运行期状态。
     *
     * @return 状态快照
     */
    @GetMapping("/state")
    public ReturnResult<Map<String, Object>> state(HttpServletRequest request) {
        authorize(request);
        return ReturnResult.ok(stateView());
    }

    /**
     * 当前手动同步任务状态。
     *
     * @return 同步任务（尚未触发返回空）
     */
    @GetMapping("/sync/state")
    public ReturnResult<Map<String, Object>> syncState(HttpServletRequest request) {
        authorize(request);
        Map<String, Object> view = stateView();
        ScatterSyncState.Task task = syncState.current();
        if (task != null) {
            view.put("syncTaskId", task.taskId());
            view.put("syncTaskState", task.state());
            view.put("syncStartedAtMillis", task.startedAtMillis());
            view.put("syncFinishedAtMillis", task.finishedAtMillis());
            view.put("discoveryRounds", task.discoveryRounds());
            view.put("syncError", task.error());
        }
        return ReturnResult.ok(view);
    }

    /**
     * 取消运行中的手动同步（best-effort：仅标记，调度线程不可中断时等其跑完）。
     *
     * @return 操作后的状态
     */
    @PostMapping("/sync/cancel")
    public ReturnResult<Map<String, Object>> syncCancel(HttpServletRequest request) {
        authorize(request);
        ScatterSyncState.Task task = syncState.current();
        if (task != null && task.isRunning()) {
            syncState.fail(task.taskId(), "已取消（手动）");
            audit(request, "sync-cancel", "taskId=" + task.taskId());
        }
        return ReturnResult.ok(stateView());
    }

    /**
     * 排空：暂停本节点对外转发，并把业务权重降为 0。
     *
     * @return 操作后的状态
     */
    @PostMapping("/drain")
    public ReturnResult<Map<String, Object>> drain(HttpServletRequest request) {
        authorize(request);
        if (!state.isDrained()) {
            double before = state.currentWeight();
            state.setWeightBeforeDrain(before);
            state.setDrained(true);
            applyWeight(0.0D);
            state.setCurrentWeight(0.0D);
            log.info("[Scatter] 已进入排空: nodeId={}, 原权重={}", spec.nodeId(), state.weightBeforeDrain());
            audit(request, "drain", "权重 " + before + " -> 0");
        }
        return ReturnResult.ok(stateView());
    }

    /**
     * 解除排空：恢复转发，并把业务权重恢复为进入排空前的值。
     *
     * @return 操作后的状态
     */
    @PostMapping("/undrain")
    public ReturnResult<Map<String, Object>> undrain(HttpServletRequest request) {
        authorize(request);
        if (state.isDrained()) {
            double restore = state.weightBeforeDrain();
            state.setDrained(false);
            applyWeight(restore);
            state.setCurrentWeight(restore);
            log.info("[Scatter] 已解除排空: nodeId={}, 恢复权重={}", spec.nodeId(), restore);
            audit(request, "undrain", "权重恢复为 " + restore);
        }
        return ReturnResult.ok(stateView());
    }

    /**
     * 运行期切换负载均衡策略。
     *
     * @param value 策略名（weight / random / round 或自定义 SPI 名）；空白表示恢复配置值
     * @return 操作后的状态
     */
    @PutMapping("/strategy")
    public ReturnResult<Map<String, Object>> strategy(@RequestParam(value = "value", required = false) String value,
                                                       HttpServletRequest request) {
        authorize(request);
        String before = state.strategyOverride();
        state.setStrategyOverride(value);
        log.info("[Scatter] 策略覆盖已更新: nodeId={}, override={}", spec.nodeId(), state.strategyOverride());
        audit(request, "strategy", "策略 " + before + " -> " + state.strategyOverride());
        return ReturnResult.ok(stateView());
    }

    /**
     * 运行期调整业务端点权重（0~100，超出按边界截断）。
     *
     * @param value 权重
     * @return 操作后的状态
     */
    @PutMapping("/weight")
    public ReturnResult<Map<String, Object>> weight(@RequestParam("value") double value,
                                                     HttpServletRequest request) {
        authorize(request);
        double before = state.currentWeight();
        double weight = Math.max(0.0D, Math.min(100.0D, value));
        applyWeight(weight);
        state.setCurrentWeight(weight);
        log.info("[Scatter] 业务权重已更新: nodeId={}, weight={}", spec.nodeId(), weight);
        audit(request, "weight", "权重 " + before + " -> " + weight);
        return ReturnResult.ok(stateView());
    }

    /**
     * 手动触发一次发现轮（任务化：立即受理，后台执行一轮，不阻塞请求线程）。
     *
     * @return 受理结果（含 taskId 与当前状态）
     */
    @PostMapping("/sync")
    public ReturnResult<Map<String, Object>> syncNow(HttpServletRequest request) {
        authorize(request);
        ScatterSyncState.Task task = syncState.submit();
        if (task.isRunning()) {
            ScatterServiceDiscovery discovery = scatter.discovery();
            if (discovery instanceof AbstractScatterDiscovery) {
                AbstractScatterDiscovery abstractDiscovery = (AbstractScatterDiscovery) discovery;
                // 整体超时收口：网段扫描里单次 connect 无超时会把一轮拖死，
                // 后台线程用 Future.get(55s) 兜底，超时判失败并释放任务状态。
                java.util.concurrent.Future<Long> future = syncExecutor.submit(abstractDiscovery::triggerDiscoveryRound);
                syncExecutor.execute(() -> {
                    try {
                        long rounds = future.get(55, java.util.concurrent.TimeUnit.SECONDS);
                        syncState.complete(task.taskId(), rounds);
                        audit(null, "sync", "taskId=" + task.taskId() + " 完成 rounds=" + rounds);
                    } catch (java.util.concurrent.TimeoutException e) {
                        future.cancel(true);
                        syncState.fail(task.taskId(), "发现轮超时（55s 网段扫描未完成）");
                        audit(null, "sync-failed", "taskId=" + task.taskId() + " 超时");
                    } catch (Exception e) {
                        syncState.fail(task.taskId(), e.getMessage());
                        audit(null, "sync-failed", "taskId=" + task.taskId() + " " + e.getMessage());
                    }
                });
            } else {
                syncState.fail(task.taskId(), "当前发现实现不支持手动触发");
            }
        }
        Map<String, Object> view = stateView();
        view.put("syncTaskId", task.taskId());
        view.put("syncTaskState", task.state());
        view.put("syncStartedAtMillis", task.startedAtMillis());
        view.put("discoveryRounds", task.discoveryRounds());
        log.info("[Scatter] 已受理手动发现轮: nodeId={}, taskId={}", spec.nodeId(), task.taskId());
        audit(request, "sync-accepted", "taskId=" + task.taskId());
        return ReturnResult.ok(view);
    }

    /**
     * 重置转发统计与熔断状态（本进程视角，重置点回到当前时刻；含熔断一并清零）。
     *
     * @return 操作后的状态
     */
    @PostMapping("/metrics/reset")
    public ReturnResult<Map<String, Object>> resetMetrics(HttpServletRequest request) {
        authorize(request);
        if (metrics != null) {
            metrics.reset();
        }
        if (filterProvider != null) {
            try {
                SelfBalanceFilter filter = filterProvider.getIfAvailable();
                if (filter != null) {
                    filter.resetBreaker();
                }
            } catch (Exception e) {
                log.debug("[Scatter] 重置熔断状态失败: {}", e.getMessage());
            }
        }
        log.info("[Scatter] 转发统计已重置: nodeId={}", spec.nodeId());
        audit(request, "metrics-reset", "统计与熔断已重置");
        return ReturnResult.ok(stateView());
    }

    /**
     * 把权重写入本节点业务端点（updateService 按 serverId 合并）。
     *
     * @param weight 权重
     */
    private void applyWeight(double weight) {
        Map<String, String> metadata = new java.util.LinkedHashMap<>();
        metadata.put("context-path", spec.contextPath() == null ? "" : spec.contextPath());
        metadata.put("node-id", spec.nodeId());
        metadata.put("owner-node-id", spec.nodeId());
        metadata.put("self-balance", String.valueOf(properties.isSelfBalance()));
        if (properties.getMetadata() != null) {
            metadata.putAll(properties.getMetadata());
        }
        Discovery business = Discovery.builder()
                .id(spec.businessServerId())
                .serverId(spec.businessServerId())
                .scatterId(spec.group())
                .protocol("http")
                .host(spec.announceHost())
                .port(spec.serverPort())
                .uriSpec(spec.servicePath())
                .weight(weight)
                .metadata(metadata)
                .build();
        scatter.discovery().updateService(spec.servicePath(), business);
    }

    /**
     * 运行期状态视图。
     *
     * @return 状态视图
     */
    private Map<String, Object> stateView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("drained", state.isDrained());
        view.put("strategyOverride", state.strategyOverride());
        view.put("effectiveStrategy", state.effectiveStrategy(properties.getBalanceStrategy()));
        view.put("currentWeight", state.currentWeight());
        view.put("weightBeforeDrain", state.weightBeforeDrain());
        view.put("writeEnabled", true);
        return view;
    }

    /**
     * 写端点鉴权（兼容口径，与宿主 {@code PermissionControlInterceptor} 一致）：
     * 无身份源（无 {@code AuthService} 或其实现为默认空实现）时无法判定身份，放行并审计为
     * {@code anonymous}；宿主真实接入后由拦截器在进入控制器前拦截，未登录返回 401。
     * 本方法只负责取操作人供审计，不再抛异常拦截（避免与拦截器双重判定、避免 409 假冲突）。
     *
     * @param request 当前请求（可为 {@code null}）
     * @return 操作人标识（无身份源为 {@code anonymous}）
     */
    private String authorize(HttpServletRequest request) {
        if (authService == null) {
            return "anonymous";
        }
        try {
            CurrentUser user = authService.getCurrentUser();
            if (user == null) {
                return "anonymous";
            }
            if (user.getUsername() != null && !user.getUsername().isBlank()) {
                return user.getUsername();
            }
            return user.getUserId() == null ? "anonymous" : String.valueOf(user.getUserId());
        } catch (Exception e) {
            log.debug("[Scatter] 取操作人失败（按匿名继续）: {}", e.getMessage());
            return "anonymous";
        }
    }

    /**
     * 记录 admin 审计（操作人 + IP + 动作 + 摘要进事件历史与日志）。
     *
     * <p>后台线程（同步完成回调）调用时 {@code request} 可能已不可用，此时操作人/IP 取不到，
     * 落 {@code anonymous@-}，不抛异常。</p>
     *
     * @param request 当前请求或 {@code null}（后台回调时传 {@code null}）
     * @param action  动作名
     * @param detail  操作摘要
     */
    private void audit(HttpServletRequest request, String action, String detail) {
        String operator = "anonymous";
        if (authService != null) {
            try {
                CurrentUser user = authService.getCurrentUser();
                if (user != null) {
                    operator = user.getUsername() != null && !user.getUsername().isBlank()
                            ? user.getUsername()
                            : String.valueOf(user.getUserId());
                }
            } catch (Exception ignored) {
                operator = "unknown";
            }
        }
        String ip = "-";
        try {
            if (request != null) {
                ip = request.getRemoteAddr();
            }
        } catch (Exception ignored) {
            ip = "-";
        }
        String summary = operator + "@" + ip + " " + (detail == null ? "" : detail);
        if (history != null) {
            history.recordAdmin(action, summary);
        }
        log.info("[Scatter][ADMIN] {} nodeId={} operator={} ip={} detail={}",
                action, spec.nodeId(), operator, ip, detail);
    }
}
