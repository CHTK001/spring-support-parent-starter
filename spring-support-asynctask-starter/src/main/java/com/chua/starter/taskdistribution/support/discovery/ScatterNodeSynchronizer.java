package com.chua.starter.taskdistribution.support.discovery;

import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.network.discovery.Event;
import com.chua.common.support.network.discovery.ServiceDiscoveryListener;
import com.chua.common.support.scatter.Scatter;
import com.chua.common.support.taskdistribution.node.NodeMeta;
import com.chua.common.support.taskdistribution.node.NodeTable;
import com.chua.common.support.utils.StringUtils;
import com.chua.common.support.utils.ThreadUtils;
import com.chua.starter.taskdistribution.support.properties.TaskDistributionProperties;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * scatter 节点同步器：把 scatter 发现的 http 业务端点同步进 {@link NodeTable}。
 *
 * <p>scatter 的成员表里同时有组网条目（{@code protocol=tcp/udp}，端口是组网端口）和
 * 业务条目（{@code protocol=http}，端口是 {@code server.port}）。任务派发只能打业务条目，
 * 因此这里只登记 {@code http} 且端口有效的实例，并把 {@code serverId} 当作工作端节点标识
 * （与 {@code targetNodeId} 对齐）。本机业务条目（{@code nodeId:http}）跳过，避免自己派给自己。</p>
 *
 * <p>没有装配 scatter 时本类为 no-op；静态 {@code plugin.taskdistribution.nodes[]} 仍然有效。</p>
 *
 * @since 4.0.0.51
 * @author CH
 */
@Slf4j
public final class ScatterNodeSynchronizer implements AutoCloseable {

    /**
     * 业务端点协议标识
     */
    private static final String PROTOCOL_HTTP = "http";

    /**
     * scatter 聚合入口，未装配时为 null
     */
    private final Scatter scatter;

    /**
     * 节点注册表
     */
    private final NodeTable nodeTable;

    /**
     * 服务分组
     */
    private final String servicePath;

    /**
     * 本机业务端点标识（nodeId:http）
     */
    private final String selfServerId;

    /**
     * 刷新周期（毫秒）
     */
    private final long refreshMillis;

    /**
     * 上一轮登记过的节点（用于摘除已下线实例）
     */
    private volatile Set<String> registered = Set.of();

    /**
     * 调度器，未装配 scatter 时为 null
     */
    private final ScheduledExecutorService scheduler;

    private final ServiceDiscoveryListener discoveryListener = this::onDiscoveryEvent;

    private final Set<String> listenerRegistered = ConcurrentHashMap.newKeySet();

    /**
     * 构造。
     *
     * @param nodeTable 节点注册表
     * @param scatter   scatter 聚合入口，可为 null
     * @param properties 任务分发配置
     */
    public ScatterNodeSynchronizer(NodeTable nodeTable, Scatter scatter, TaskDistributionProperties properties) {
        this.nodeTable = nodeTable;
        this.scatter = scatter;
        this.refreshMillis = properties.getScatterRefreshMillis() > 0
                ? properties.getScatterRefreshMillis() : 5_000L;
        if (scatter == null || !properties.isScatterEnabled()) {
            this.servicePath = null;
            this.selfServerId = null;
            this.scheduler = null;
            return;
        }
        String configuredPath = properties.getScatterServicePath();
        String ownPath = scatter.discovery().getSetting() == null
                ? null : scatter.discovery().getSetting().getServicePath();
        this.servicePath = normalizePath(StringUtils.isEmpty(configuredPath) ? ownPath : configuredPath);
        String nodeId = scatter.discovery().getSetting() == null
                ? null : scatter.discovery().getSetting().getNodeId();
        this.selfServerId = StringUtils.isEmpty(nodeId) ? null : nodeId + ":" + PROTOCOL_HTTP;
        if (StringUtils.isEmpty(servicePath)) {
            this.scheduler = null;
            log.info("[taskdistribution] scatter 未声明服务分组，跳过节点同步");
            return;
        }
        this.scheduler = new java.util.concurrent.ScheduledThreadPoolExecutor(1,
                ThreadUtils.newThreadFactory("taskdistribution-scatter-sync"));
    }

    /**
     * 启动同步（立即同步一次，之后按周期刷新）。
     */
    public void start() {
        if (scheduler == null) {
            return;
        }
        registerListener();
        sync();
        scheduler.scheduleAtFixedRate(this::sync, refreshMillis, refreshMillis, TimeUnit.MILLISECONDS);
        log.info("[taskdistribution] scatter 节点同步已启动 servicePath={} refresh={}ms",
                servicePath, refreshMillis);
    }

    /**
     * 订阅自动发现事件（ADD/UPDATE/REMOVE），事件直达触发增量同步。
     */
    private void registerListener() {
        try {
            if (scatter != null && scatter.discovery() != null && servicePath != null) {
                scatter.discovery().subscribe(servicePath, discoveryListener);
                listenerRegistered.add(servicePath);
            }
        } catch (Throwable error) {
            log.warn("[taskdistribution] scatter 发现订阅失败，回退周期同步: {}", error.getMessage());
        }
    }

    /**
     * 发现事件：只同步命中的成员；增量同步共享同一把入口。
     *
     * @param serverName     服务名
     * @param discovery      实例
     * @param event          事件类型
     */
    private void onDiscoveryEvent(String serverName, Discovery discovery, Event event) {
        if (discovery == null) {
            return;
        }
        String nodeId = StringUtils.isNotEmpty(discovery.getServerId())
                ? discovery.getServerId() : discovery.getId();
        if (StringUtils.isEmpty(nodeId) || nodeId.equals(selfServerId)) {
            return;
        }
        if (event == Event.REMOVE) {
            nodeTable.unregister(nodeId);
            registered = new LinkedHashSet<>(registered);
            registered.remove(nodeId);
            return;
        }
        if (discovery.getProtocol() != null
                && !PROTOCOL_HTTP.equalsIgnoreCase(discovery.getProtocol())) {
            return;
        }
        sync();
    }

    /**
     * 同步一次。
     */
    public void sync() {
        if (scheduler == null) {
            return;
        }
        try {
            Set<Discovery> discovered = scatter.discovery().getServiceAll(servicePath);
            Map<String, NodeMeta> next = new LinkedHashMap<>();
            for (Discovery discovery : discovered) {
                if (discovery == null || discovery.getPort() <= 0 || StringUtils.isEmpty(discovery.getHost())) {
                    continue;
                }
                if (discovery.getProtocol() != null
                        && !PROTOCOL_HTTP.equalsIgnoreCase(discovery.getProtocol())) {
                    continue;
                }
                String nodeId = StringUtils.isNotEmpty(discovery.getServerId())
                        ? discovery.getServerId() : discovery.getId();
                if (StringUtils.isEmpty(nodeId) || nodeId.equals(selfServerId)) {
                    continue;
                }
                Map<String, String> tags = discovery.getMetadata() == null
                        ? new LinkedHashMap<>() : new LinkedHashMap<>(discovery.getMetadata());
                next.put(nodeId, NodeMeta.builder()
                        .nodeId(nodeId)
                        .host(discovery.getHost())
                        .port(discovery.getPort())
                        .weight(Math.max(1, (int) Math.round(discovery.getWeight())))
                        .tags(tags)
                        .build());
            }
            next.values().forEach(nodeTable::register);
            Set<String> stale = new LinkedHashSet<>(registered);
            stale.removeAll(next.keySet());
            stale.forEach(nodeTable::unregister);
            registered = next.keySet();
        } catch (Throwable error) {
            log.warn("[taskdistribution] scatter 节点同步失败 servicePath={} cause={}",
                    servicePath, error.getMessage());
        }
    }

    /**
     * 规范化服务分组路径：scatter 的缓存键带前导斜杠，查询也必须带。
     *
     * @param path 原始路径
     * @return 带前导斜杠的路径；空值返回 null
     */
    private static String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        String value = path.trim();
        return value.startsWith("/") ? value : "/" + value;
    }

    /**
     * 停止同步。
     */
    @Override
    public void close() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        if (scatter != null && scatter.discovery() != null) {
            listenerRegistered.forEach(path -> scatter.discovery().unsubscribe(path, discoveryListener));
        }
    }
}
