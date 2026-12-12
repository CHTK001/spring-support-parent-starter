package com.chua.starter.scatter.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.scatter.Scatter;
import com.chua.common.support.scatter.ScatterServiceDiscovery;
import com.chua.common.support.scatter.discovery.AbstractScatterDiscovery;
import com.chua.starter.scatter.support.configuration.ScatterConfiguration.ScatterNodeSpec;
import com.chua.starter.scatter.support.metrics.ScatterMetrics;
import com.chua.starter.scatter.support.properties.ScatterProperties;
import com.chua.starter.scatter.support.runtime.ScatterRuntimeState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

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
     * 构造方法。
     *
     * @param scatter    scatter 聚合入口
     * @param spec       节点规格
     * @param properties scatter 配置
     * @param state      运行期状态
     */
    public ScatterAdminController(Scatter scatter, ScatterNodeSpec spec,
                                  ScatterProperties properties, ScatterRuntimeState state) {
        this(scatter, spec, properties, state, null);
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
        this.scatter = scatter;
        this.spec = spec;
        this.properties = properties;
        this.state = state;
        this.metrics = metrics;
    }

    /**
     * 当前运行期状态。
     *
     * @return 状态快照
     */
    @GetMapping("/state")
    public ReturnResult<Map<String, Object>> state() {
        return ReturnResult.ok(stateView());
    }

    /**
     * 排空：暂停本节点对外转发，并把业务权重降为 0。
     *
     * @return 操作后的状态
     */
    @PostMapping("/drain")
    public ReturnResult<Map<String, Object>> drain() {
        if (!state.isDrained()) {
            state.setWeightBeforeDrain(state.currentWeight());
            state.setDrained(true);
            applyWeight(0.0D);
            state.setCurrentWeight(0.0D);
            log.info("[Scatter] 已进入排空: nodeId={}, 原权重={}", spec.nodeId(), state.weightBeforeDrain());
        }
        return ReturnResult.ok(stateView());
    }

    /**
     * 解除排空：恢复转发，并把业务权重恢复为进入排空前的值。
     *
     * @return 操作后的状态
     */
    @PostMapping("/undrain")
    public ReturnResult<Map<String, Object>> undrain() {
        if (state.isDrained()) {
            double restore = state.weightBeforeDrain();
            state.setDrained(false);
            applyWeight(restore);
            state.setCurrentWeight(restore);
            log.info("[Scatter] 已解除排空: nodeId={}, 恢复权重={}", spec.nodeId(), restore);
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
    public ReturnResult<Map<String, Object>> strategy(@RequestParam(value = "value", required = false) String value) {
        state.setStrategyOverride(value);
        log.info("[Scatter] 策略覆盖已更新: nodeId={}, override={}", spec.nodeId(), state.strategyOverride());
        return ReturnResult.ok(stateView());
    }

    /**
     * 运行期调整业务端点权重（0~100，超出按边界截断）。
     *
     * @param value 权重
     * @return 操作后的状态
     */
    @PutMapping("/weight")
    public ReturnResult<Map<String, Object>> weight(@RequestParam("value") double value) {
        double weight = Math.max(0.0D, Math.min(100.0D, value));
        applyWeight(weight);
        state.setCurrentWeight(weight);
        log.info("[Scatter] 业务权重已更新: nodeId={}, weight={}", spec.nodeId(), weight);
        return ReturnResult.ok(stateView());
    }

    /**
     * 手动触发一次发现轮（立即与各节点对齐成员表，不必等下一周期）。
     *
     * @return 操作后的状态（含本次轮次计数）
     */
    @PostMapping("/sync")
    public ReturnResult<Map<String, Object>> syncNow() {
        long rounds = -1L;
        try {
            ScatterServiceDiscovery discovery = scatter.discovery();
            if (discovery instanceof AbstractScatterDiscovery) {
                rounds = ((AbstractScatterDiscovery) discovery).triggerDiscoveryRound();
            }
        } catch (Exception e) {
            throw new IllegalStateException("触发发现轮失败: " + e.getMessage(), e);
        }
        Map<String, Object> view = stateView();
        view.put("discoveryRounds", rounds);
        log.info("[Scatter] 已手动触发发现轮: nodeId={}, rounds={}", spec.nodeId(), rounds);
        return ReturnResult.ok(view);
    }

    /**
     * 重置转发统计（本进程视角，重置点回到当前时刻）。
     *
     * @return 操作后的状态
     */
    @PostMapping("/metrics/reset")
    public ReturnResult<Map<String, Object>> resetMetrics() {
        if (metrics != null) {
            metrics.reset();
            log.info("[Scatter] 转发统计已重置: nodeId={}", spec.nodeId());
        }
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
}
