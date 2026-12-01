package com.chua.starter.scatter.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.scatter.Scatter;
import com.chua.common.support.scatter.ScatterMemberInfo;
import com.chua.common.support.scatter.ScatterServiceDiscovery;
import com.chua.common.support.scatter.ScatterStats;
import com.chua.starter.scatter.support.configuration.ScatterConfiguration.ScatterNodeSpec;
import com.chua.starter.scatter.support.metrics.ScatterMetrics;
import com.chua.starter.scatter.support.properties.ScatterProperties;
import com.chua.starter.scatter.support.runtime.ScatterRuntimeState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * scatter 只读管理端点：组网态势、成员表与服务池。
 *
 * <p>仅当 {@code plugin.scatter.enabled=true} 且 {@code plugin.scatter.management.enabled=true}、
 * 宿主为 Servlet Web 应用时由 {@code ScatterManagementConfiguration} 注册；
 * 缺省不装配，对宿主零影响。</p>
 *
 * <p>所有端点为只读操作，数据取自本宿主 JVM 内的 scatter 实例（自节点视角），
 * 不跨宿主聚合、不做任何写操作。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Slf4j
@RestController
@RequestMapping("/scatter")
public class ScatterManagementController {

    /**
     * scatter 聚合入口。
     */
    private final Scatter scatter;

    /**
     * 节点规格（配置推导后的口径）。
     */
    private final ScatterNodeSpec spec;

    /**
     * scatter 配置。
     */
    private final ScatterProperties properties;

    /**
     * self-balance 转发统计。
     */
    private final ScatterMetrics metrics;

    /**
     * 运行期状态（排空 / 策略覆盖 / 权重），可为 {@code null}。
     */
    private final ScatterRuntimeState state;

    /**
     * 构造方法。
     *
     * @param scatter    scatter 聚合入口
     * @param spec       节点规格
     * @param properties scatter 配置
     * @param metrics    self-balance 转发统计
     * @param state      运行期状态（可为 {@code null}）
     */
    public ScatterManagementController(Scatter scatter, ScatterNodeSpec spec,
                                       ScatterProperties properties, ScatterMetrics metrics,
                                       ScatterRuntimeState state) {
        this.scatter = scatter;
        this.spec = spec;
        this.properties = properties;
        this.metrics = metrics;
        this.state = state;
    }

    /**
     * 组网态势：节点口径 + 运行观测快照 + self-balance 转发统计。
     *
     * @return 组网态势
     */
    @GetMapping("/status")
    public ReturnResult<Map<String, Object>> status() {
        ScatterStats stats = safeStats();
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("nodeId", spec.nodeId());
        node.put("host", spec.host());
        node.put("announceHost", spec.announceHost());
        node.put("meshPort", spec.port());
        node.put("serverPort", spec.serverPort());
        node.put("servicePath", spec.servicePath());
        node.put("group", spec.group());
        node.put("contextPath", spec.contextPath());
        node.put("businessServerId", spec.businessServerId());
        node.put("selfBalance", properties.isSelfBalance());
        node.put("balanceStrategy", properties.getBalanceStrategy());
        node.put("maxForwardBodyBytes", properties.getMaxForwardBodyBytes());

        Map<String, Object> mesh = new LinkedHashMap<>();
        if (stats != null) {
            mesh.put("nodeId", stats.getNodeId());
            mesh.put("groupId", stats.getGroupId());
            mesh.put("protocol", stats.getProtocol());
            mesh.put("mode", stats.getMode());
            mesh.put("memberCount", stats.getMemberCount());
            mesh.put("discoveryRounds", stats.getDiscoveryRounds());
            mesh.put("roundFailures", stats.getRoundFailures());
            mesh.put("syncSuccesses", stats.getSyncSuccesses());
            mesh.put("syncFailures", stats.getSyncFailures());
            mesh.put("heartbeatsSent", stats.getHeartbeatsSent());
            mesh.put("heartbeatFailures", stats.getHeartbeatFailures());
            mesh.put("nodesAdded", stats.getNodesAdded());
            mesh.put("nodesUpdated", stats.getNodesUpdated());
            mesh.put("nodesRemoved", stats.getNodesRemoved());
            mesh.put("lastRoundAtMillis", stats.getLastRoundAtMillis());
            Map<String, Object> frames = new LinkedHashMap<>();
            frames.put("req", stats.getReqFramesReceived());
            frames.put("push", stats.getPushFramesReceived());
            frames.put("elec", stats.getElecFramesReceived());
            frames.put("disc", stats.getDiscFramesReceived());
            frames.put("leave", stats.getLeaveFramesReceived());
            frames.put("unknown", stats.getUnknownFrames());
            frames.put("authFail", stats.getAuthFailFrames());
            frames.put("rejectedMembers", stats.getRejectedMembers());
            frames.put("discRateLimited", stats.getDiscRateLimited());
            mesh.put("frames", frames);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("node", node);
        body.put("mesh", mesh);
        Map<String, Object> forward = new LinkedHashMap<>();
        if (metrics != null) {
            ScatterMetrics.ForwardStats snapshot = metrics.snapshot();
            forward.put("local", snapshot.local());
            forward.put("forwarded", snapshot.forwarded());
            forward.put("failed", snapshot.failed());
            forward.put("retried", snapshot.retried());
            forward.put("skipped", snapshot.skipped());
            forward.put("skippedByReason", snapshot.skippedByReason());
            forward.put("p95LatencyMillis", snapshot.p95LatencyMillis());
            forward.put("avgLatencyMillis", snapshot.avgLatencyMillis());
            forward.put("latencySamples", snapshot.latencySamples());
        }
        body.put("forward", forward);
        Map<String, Object> management = new LinkedHashMap<>();
        management.put("writeEnabled", properties.getManagement() != null
                && properties.getManagement().isWriteEnabled());
        management.put("drained", state != null && state.isDrained());
        management.put("strategyOverride", state == null ? null : state.strategyOverride());
        management.put("effectiveStrategy", state == null
                ? properties.getBalanceStrategy() : state.effectiveStrategy(properties.getBalanceStrategy()));
        management.put("currentWeight", state == null ? 1.0D : state.currentWeight());
        body.put("management", management);
        return ReturnResult.ok(body);
    }

    /**
     * 成员表（含组网控制面条目与已登记的业务端点条目）。
     *
     * @return 成员快照列表
     */
    @GetMapping("/members")
    public ReturnResult<List<ScatterMemberInfo>> members() {
        ScatterStats stats = safeStats();
        List<ScatterMemberInfo> members = stats == null || stats.getMembers() == null
                ? List.of() : new ArrayList<>(stats.getMembers());
        return ReturnResult.ok(members);
    }

    /**
     * 服务池：本服务分组下登记的全部实例（tcp/udp 控制面条目与 http 业务条目并存）。
     *
     * @return 服务池快照
     */
    @GetMapping("/pool")
    public ReturnResult<Map<String, Object>> pool() {
        List<Discovery> instances = new ArrayList<>();
        try {
            ScatterServiceDiscovery discovery = scatter.discovery();
            if (discovery != null) {
                Set<Discovery> all = discovery.getServiceAll(spec.servicePath());
                if (all != null) {
                    instances.addAll(all);
                }
            }
        } catch (Exception e) {
            log.warn("[Scatter] 读取服务池失败: {}", e.getMessage());
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("servicePath", spec.servicePath());
        body.put("total", instances.size());
        body.put("instances", instances);
        return ReturnResult.ok(body);
    }

    /**
     * 读取运行观测快照；发现实例异常时返回 {@code null}（端点降级为空数据，不抛 500）。
     *
     * @return 观测快照；读取失败返回 {@code null}
     */
    private ScatterStats safeStats() {
        try {
            ScatterServiceDiscovery discovery = scatter.discovery();
            return discovery == null ? null : discovery.stats();
        } catch (Exception e) {
            log.warn("[Scatter] 读取运行观测快照失败: {}", e.getMessage());
            return null;
        }
    }
}
