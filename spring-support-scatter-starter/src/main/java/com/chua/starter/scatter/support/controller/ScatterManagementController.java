package com.chua.starter.scatter.support.controller;

import com.chua.common.support.lang.code.ReturnResult;
import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.scatter.Scatter;
import com.chua.common.support.scatter.ScatterMemberInfo;
import com.chua.common.support.scatter.ScatterServiceDiscovery;
import com.chua.common.support.scatter.ScatterStats;
import com.chua.starter.scatter.support.configuration.ScatterConfiguration.ScatterNodeSpec;
import com.chua.starter.scatter.support.event.ScatterMemberEvent;
import com.chua.starter.scatter.support.event.ScatterMemberEventHistory;
import com.chua.starter.scatter.support.filter.ScatterPeerBreaker;
import com.chua.starter.scatter.support.filter.SelfBalanceFilter;
import com.chua.starter.scatter.support.metrics.ScatterMetrics;
import com.chua.starter.scatter.support.properties.ScatterProperties;
import com.chua.starter.scatter.support.runtime.ScatterRuntimeState;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
     * self-balance Filter（取熔断快照；未装配时为空）。
     */
    private final ObjectProvider<SelfBalanceFilter> filterProvider;

    /**
     * 成员变更事件历史。
     */
    private final ScatterMemberEventHistory history;

    /**
     * 构造方法。
     *
     * @param scatter    scatter 聚合入口
     * @param spec       节点规格
     * @param properties scatter 配置
     * @param metrics    self-balance 转发统计
     * @param state      运行期状态（可为 {@code null}）
     * @param history    事件历史（可为 {@code null}）
     */
    public ScatterManagementController(Scatter scatter, ScatterNodeSpec spec,
                                       ScatterProperties properties, ScatterMetrics metrics,
                                       ScatterRuntimeState state, ScatterMemberEventHistory history) {
        this(scatter, spec, properties, metrics, state, history, null);
    }

    /**
     * 构造方法（带 Filter 提供器）。
     *
     * @param scatter        scatter 聚合入口
     * @param spec           节点规格
     * @param properties     scatter 配置
     * @param metrics        self-balance 转发统计
     * @param state          运行期状态（可为 {@code null}）
     * @param history        事件历史（可为 {@code null}）
     * @param filterProvider Filter 提供器（可为 {@code null}）
     */
    public ScatterManagementController(Scatter scatter, ScatterNodeSpec spec,
                                       ScatterProperties properties, ScatterMetrics metrics,
                                       ScatterRuntimeState state, ScatterMemberEventHistory history,
                                       ObjectProvider<SelfBalanceFilter> filterProvider) {
        this.scatter = scatter;
        this.spec = spec;
        this.properties = properties;
        this.metrics = metrics;
        this.state = state;
        this.history = history;
        this.filterProvider = filterProvider;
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
            // 拆分计数：控制面条目（tcp/udp）与业务端点条目（http），避免双条目误读为双节点
            int meshNodes = 0;
            int endpoints = 0;
            if (stats.getMembers() != null) {
                for (ScatterMemberInfo member : stats.getMembers()) {
                    if (member == null) {
                        continue;
                    }
                    if ("http".equalsIgnoreCase(member.getProtocol())) {
                        endpoints++;
                    } else {
                        meshNodes++;
                    }
                }
            }
            mesh.put("nodeCount", meshNodes);
            mesh.put("endpointCount", endpoints);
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
            forward.put("resetAtMillis", snapshot.resetAtMillis());
            Map<String, Object> peersView = new LinkedHashMap<>();
            snapshot.peers().forEach((serverId, peer) -> {
                Map<String, Object> peerMap = new LinkedHashMap<>();
                peerMap.put("serverId", peer.serverId());
                peerMap.put("forwarded", peer.forwarded());
                peerMap.put("failed", peer.failed());
                peerMap.put("failureRate", peer.failureRate());
                peerMap.put("avgLatencyMillis", peer.avgLatencyMillis());
                peerMap.put("samples", peer.samples());
                peersView.put(serverId, peerMap);
            });
            forward.put("peers", peersView);
        }
        forward.put("breakers", breakerViews());
        body.put("forward", forward);
        body.put("config", configView());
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
     * 服务池：指定服务分组下登记的全部实例（tcp/udp 控制面条目与 http 业务条目并存）。
     *
     * @param path 服务分组（发现路径），缺省为本节点分组
     * @return 服务池快照
     */
    @GetMapping("/pool")
    public ReturnResult<Map<String, Object>> pool(
            @RequestParam(value = "path", required = false) String path) {
        String servicePath = path == null || path.isBlank() ? spec.servicePath() : normalizePath(path);
        List<Map<String, Object>> instances = new ArrayList<>();
        try {
            ScatterServiceDiscovery discovery = scatter.discovery();
            if (discovery != null) {
                Set<Discovery> all = discovery.getServiceAll(servicePath);
                if (all != null) {
                    for (Discovery d : all) {
                        instances.add(instanceView(d, servicePath));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[Scatter] 读取服务池失败: {}", e.getMessage());
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("servicePath", servicePath);
        body.put("total", instances.size());
        body.put("instances", instances);
        return ReturnResult.ok(body);
    }

    /**
     * 成员变更事件历史（最新在前）。
     *
     * @param limit 最多返回条数，缺省 60（上限 200）
     * @return 事件历史
     */
    @GetMapping("/events")
    public ReturnResult<Map<String, Object>> events(
            @RequestParam(value = "limit", required = false, defaultValue = "60") int limit) {
        int capped = Math.max(1, Math.min(200, limit));
        List<Map<String, Object>> items = new ArrayList<>();
        if (history != null) {
            for (ScatterMemberEvent event : history.list(capped)) {
                Discovery d = event.discovery();
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("occurredAtMillis", event.occurredAtMillis());
                item.put("serviceName", event.serviceName());
                item.put("event", event.event() == null ? "" : event.event().name());
                item.put("serverId", d == null ? "" : d.getServerId());
                item.put("host", d == null ? "" : d.getHost());
                item.put("port", d == null ? 0 : d.getPort());
                item.put("protocol", d == null ? "" : d.getProtocol());
                item.put("weight", d == null ? 0D : d.getWeight());
                try {
                    item.put("metadata", d == null || d.getMetadata() == null ? Map.of() : d.getMetadata());
                } catch (Exception ignored) {
                    item.put("metadata", Map.of());
                }
                items.add(item);
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("total", history == null ? 0 : history.size());
        body.put("items", items);
        return ReturnResult.ok(body);
    }

    /**
     * 故障与熔断诊断（鉴权失败帧、冷却中对端、失败率最高的对端；只读）。
     *
     * @return 诊断视图
     */
    @GetMapping("/faults")
    public ReturnResult<Map<String, Object>> faults() {
        ScatterStats stats = safeStats();
        Map<String, Object> body = new LinkedHashMap<>();
        long authFail = stats == null ? 0L : stats.getAuthFailFrames();
        long rejected = stats == null ? 0L : stats.getRejectedMembers();
        long roundFailures = stats == null ? 0L : stats.getRoundFailures();
        body.put("authFailFrames", authFail);
        body.put("rejectedMembers", rejected);
        body.put("roundFailures", roundFailures);
        body.put("syncFailures", stats == null ? 0L : stats.getSyncFailures());
        body.put("heartbeatFailures", stats == null ? 0L : stats.getHeartbeatFailures());
        List<Map<String, Object>> openBreakers = new ArrayList<>();
        Map<String, Double> failureRates = new LinkedHashMap<>();
        if (metrics != null) {
            metrics.snapshot().peers().forEach((serverId, peer) -> failureRates.put(serverId, peer.failureRate()));
        }
        for (Map<String, Object> view : breakerViews()) {
            if (Boolean.TRUE.equals(view.get("open"))) {
                Map<String, Object> item = new LinkedHashMap<>(view);
                item.put("failureRate", failureRates.getOrDefault(view.get("serverId"), 0D));
                openBreakers.add(item);
            }
        }
        body.put("openBreakers", openBreakers);
        // 失败率最高的对端（无样本则空）
        if (metrics != null) {
            ScatterMetrics.ForwardStats snapshot = metrics.snapshot();
            List<ScatterMetrics.PeerView> ranked = new ArrayList<>(snapshot.peers().values());
            ranked.sort((a, b) -> Double.compare(b.failureRate(), a.failureRate()));
            List<Map<String, Object>> top = new ArrayList<>();
            for (ScatterMetrics.PeerView peer : ranked) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("serverId", peer.serverId());
                item.put("forwarded", peer.forwarded());
                item.put("failed", peer.failed());
                item.put("failureRate", peer.failureRate());
                item.put("avgLatencyMillis", peer.avgLatencyMillis());
                top.add(item);
                if (top.size() >= 5) {
                    break;
                }
            }
            body.put("topFailurePeers", top);
        } else {
            body.put("topFailurePeers", List.of());
        }
        body.put("healthy", authFail == 0 && openBreakers.isEmpty() && rejected == 0);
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

    /**
     * 熔断状态视图（未装 Filter 或未启用熔断时返回空列表）。
     *
     * @return 熔断状态列表
     */
    private List<Map<String, Object>> breakerViews() {
        if (filterProvider == null) {
            return List.of();
        }
        try {
            SelfBalanceFilter filter = filterProvider.getIfAvailable();
            if (filter == null) {
                return List.of();
            }
            List<Map<String, Object>> views = new ArrayList<>();
            for (ScatterPeerBreaker.BreakerView view : filter.breakerSnapshot()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("serverId", view.serverId());
                item.put("failures", view.failures());
                item.put("open", view.open());
                item.put("cooldownRemainingMillis", view.cooldownRemaining());
                views.add(item);
            }
            return views;
        } catch (Exception e) {
            log.debug("[Scatter] 读取熔断状态失败: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 生效配置视图（只读；令牌只给是否启用布尔，不回显原文）。
     *
     * @return 生效配置
     */
    private Map<String, Object> configView() {
        Map<String, Object> config = new LinkedHashMap<>();
        if (properties == null) {
            return config;
        }
        config.put("protocol", properties.getProtocol());
        config.put("autoDiscovery", properties.isAutoDiscovery());
        config.put("subnet", properties.getSubnet());
        config.put("seeds", properties.getSeeds() == null ? List.of() : properties.getSeeds());
        config.put("autoDiscoveryIntervalMillis", properties.getAutoDiscoveryInterval());
        config.put("heartbeatIntervalMillis", properties.getHeartbeatInterval());
        config.put("failRemoveCount", properties.getFailRemoveCount());
        config.put("persistenceEnabled", properties.isPersistenceEnabled());
        config.put("authEnabled", properties.getAuthToken() != null && !properties.getAuthToken().isBlank());
        config.put("forwardTimeoutMillis", properties.getForwardTimeoutMillis());
        config.put("forwardRetries", properties.getForwardRetries());
        config.put("forwardBreakerThreshold", properties.getForwardBreakerThreshold());
        config.put("forwardBreakerCooldownMillis", properties.getForwardBreakerCooldownMillis());
        config.put("routingMetadataKey", properties.getRoutingMetadataKey());
        config.put("routingHeader", properties.getRoutingHeader());
        config.put("routingFallbackNormal", properties.isRoutingFallbackNormal());
        config.put("forwardExcludePrefixes",
                properties.getForwardExcludePrefixes() == null ? List.of() : properties.getForwardExcludePrefixes());
        config.put("metadata", properties.getMetadata() == null ? Map.of() : properties.getMetadata());
        config.put("managementEnabled", properties.getManagement() != null
                && properties.getManagement().isEnabled());
        config.put("writeEnabled", properties.getManagement() != null
                && properties.getManagement().isWriteEnabled());
        return config;
    }

    /**
     * 服务池条目视图（含 uriSpec 与元数据，字段与 {@link Discovery} 对齐）。
     *
     * @param d           服务条目
     * @param servicePath 查询的服务分组
     * @return 条目视图
     */
    private Map<String, Object> instanceView(Discovery d, String servicePath) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", d.getId());
        item.put("serverId", d.getServerId());
        item.put("scatterId", d.getScatterId());
        item.put("host", d.getHost());
        item.put("port", d.getPort());
        item.put("protocol", d.getProtocol());
        item.put("weight", d.getWeight());
        String uri = d.getUriSpec();
        item.put("uriSpec", uri == null || uri.isBlank() ? servicePath : uri);
        item.put("env", d.getEnv());
        item.put("metadata", d.getMetadata() == null ? Map.of() : d.getMetadata());
        return item;
    }

    /**
     * 归一化服务分组路径（补前导斜杠）。
     *
     * @param path 原路径
     * @return 归一化路径
     */
    private static String normalizePath(String path) {
        return path.startsWith("/") ? path : "/" + path;
    }
}
