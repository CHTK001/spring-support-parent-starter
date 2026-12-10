package com.chua.starter.socket.discovery;

import com.chua.common.support.network.discovery.Discovery;
import com.chua.common.support.network.net.SocketAddressUtils;
import com.chua.common.support.utils.DigestUtils;
import com.chua.common.support.utils.StringUtils;
import com.chua.starter.common.support.project.Project;
import com.chua.starter.discovery.support.service.DiscoveryService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import com.chua.common.support.utils.CollectionUtils;

/**
 * Socket 服务实例自注册。
 *
 * <p>每个开启 Socket 的实例启动时把自身对外地址注册进服务发现（挂在 self 节点），
 * 停机时反注册。设置接口聚合 {@code SocketUrl} 时按存活实例生成地址列表，
 * 多实例部署不再依赖数据库里的单个固定值，实例滚动发布后前端自动切到存活地址。</p>
 *
 * <p>注册地址与设置同步（写库兜底值）共用 {@link SocketAddressUtils} 的解析口径，
 * 保证两边算出的对外地址一致。注册元数据带 {@code svcUrl}（完整 origin，保留显式
 * https / 域名发布地址）、{@code svcHost}、{@code svcPort}，供聚合端解析。</p>
 *
 * <p>注册实例带稳定身份：{@code id}=应用 UUID、{@code serverId}={@code md5(host+port)}
 * 地址指纹——服务发现的读取路径按 serverId 幂等去重、反注册按 serverId 匹配，
 * 缺少身份的注册会被读取路径丢弃。带 TTL 的服务发现后端（如 Redis，注册记录
 * 90 秒过期）由 {@link #HEARTBEAT_INTERVAL_SECONDS} 心跳重写续期，进程崩溃后
 * 记录自然过期、不残留死实例。</p>
 */
@Slf4j
public class SocketInstanceRegistrar {

    /**
     * Socket 实例在服务发现中的服务路径，注册与存活查询共用。
     */
    public static final String SOCKET_SERVICE_PATH = "/socket/instance";

    /**
     * 注册元数据：服务发布主机。
     */
    public static final String METADATA_SVC_HOST = "svcHost";

    /**
     * 注册元数据：服务发布端口。
     */
    public static final String METADATA_SVC_PORT = "svcPort";

    /**
     * 注册元数据：服务发布地址（完整 origin）。
     */
    public static final String METADATA_SVC_URL = "svcUrl";

    /**
     * 心跳续期间隔（秒）。
     *
     * <p>带 TTL 的服务发现后端（如 Redis，注册记录 90 秒过期）要求调用方按固定间隔
     * 重写注册记录续期；30 秒间隔保证记录在 TTL 到期前至少续期两次。</p>
     */
    public static final long HEARTBEAT_INTERVAL_SECONDS = 30L;

    /**
     * 注册失败后的重试初始间隔（秒）：Redis 抖动 / 旧残值毒化等场景下首注册可能失败，
     * 不再一次性放弃，而是按 {@code plugin.socket.register-retry-max-attempts} 退避重试直到成功。
     */
    public static final long REGISTER_RETRY_INITIAL_DELAY_SECONDS = 10L;

    /**
     * 注册失败重试的最大退避间隔（秒）。
     */
    public static final long REGISTER_RETRY_MAX_DELAY_SECONDS = 60L;

    /**
     * 注册失败重试的上限次数（含首试），超过后停止重试并告警；
     * 可经 {@code plugin.socket.register-retry-max-attempts} 覆盖（&le;0 表示不限制）。
     */
    public static final long REGISTER_RETRY_MAX_ATTEMPTS_DEFAULT = 6L;

    private final DiscoveryService discoveryService;

    /**
     * 套接字服务是否启用（yaml 服务端握手开关）。
     */
    @Value("${plugin.socket.enable:false}")
    private boolean socketEnable;

    /**
     * 注册失败重试上限（含首试）。&le;0 表示不限制（一直退避重试）。
     */
    @Value("${plugin.socket.register-retry-max-attempts:" + REGISTER_RETRY_MAX_ATTEMPTS_DEFAULT + "}")
    private long registerRetryMaxAttempts;

    /**
     * 心跳续期间隔（秒），可经 {@code plugin.socket.heartbeat-interval-seconds} 覆盖。
     * 默认 30 秒（Redis 记录 90 秒 TTL，保证到期前至少续期两次）。
     */
    @Value("${plugin.socket.heartbeat-interval-seconds:" + HEARTBEAT_INTERVAL_SECONDS + "}")
    private long heartbeatIntervalSeconds;

    /**
     * 聚合空结果粘性窗口（秒），可经 {@code plugin.socket.discovery-sticky-seconds} 覆盖。
     *
     * <p>服务发现短暂不可用（Redis 抖动）或实例批量续期空窗时，聚合查询会返回空集，
     * 设置端随即回落数据库兜底值，页面地址在空窗内来回抖动。窗口内（默认 10 秒）空结果
     * 返回最近一次非空存活快照，把抖动挡在展示层之外；&le;0 表示关闭粘性。</p>
     */
    @Value("${plugin.socket.discovery-sticky-seconds:10}")
    private long discoveryStickySeconds;

    /** 首注册失败后重试调度器（成功前不启心跳） */
    private volatile ScheduledExecutorService retryExecutor;

    /** 重试退避当前间隔（秒），成功或失败重置 */
    private final AtomicInteger retryIntervalSec = new AtomicInteger(0);

    /** 记录最近一次注册失败的异常消息，供指标/日志定位 */
    private final AtomicReference<String> lastRegisterError = new AtomicReference<>();

    /** 最近一次非空聚合快照（粘性窗口内空结果回退用）；从未有过非空结果为 null */
    private volatile Set<String> lastAliveSnapshot;

    /** 最近一次非空实例明细快照（与地址聚合共用同一粘性时钟）；从未有过非空结果为 null */
    private volatile List<SocketInstanceDetail> lastInstanceDetailSnapshot;

    /** 最近一次非空聚合快照的记录时间（毫秒时间戳）；0 表示从未有过 */
    private volatile long lastAliveSnapshotAtMillis;

    @Value("${plugin.socket.host:localhost}")
    private String socketHost;

    @Value("${plugin.socket.publish-host:}")
    private String socketPublishHost;

    @Value("${plugin.socket.publish-port:-1}")
    private int socketPublishPort;

    @Value("${plugin.socket.public-url:}")
    private String socketPublicUrl;

    @Value("${plugin.socket.room[0].port:29181}")
    private int socketPort;

    private volatile boolean registered;

    /**
     * 注册实例身份（应用 UUID，实例生命周期内稳定），与框架自节点注册口径一致。
     */
    private volatile String instanceId;

    /**
     * 当前注册进服务发现的实例信息，心跳续期与停机摘除共用同一身份。
     */
    private volatile Discovery registeredDiscovery;

    /**
     * 心跳续期调度器（带 TTL 的服务发现后端需要周期性重写注册记录）。
     */
    private volatile ScheduledExecutorService heartbeatExecutor;

    public SocketInstanceRegistrar(DiscoveryService discoveryService) {
        this.discoveryService = discoveryService;
    }

    /**
     * 应用就绪后把本实例的 Socket 服务地址注册进服务发现。
     *
     * <p>注册实例带稳定身份：{@code id}=应用 UUID、{@code serverId}={@code md5(host+port)}；
     * 注册成功后启动 30 秒心跳，为带 TTL 的服务发现后端（如 Redis，记录 90 秒过期）
     * 周期性续期。注册失败不放弃：按退避间隔重试，直到成功或达到
     * {@code plugin.socket.register-retry-max-attempts} 上限。</p>
     */
    @EventListener(ApplicationReadyEvent.class)
    public void registerSelf() {
        if (!socketEnable) {
            return;
        }
        instanceId = resolveInstanceId();
        attemptRegister();
    }

    /**
     * 执行一次注册尝试。
     *
     * <p>成功：落地注册信息、重置重试状态并启动心跳续期；失败：按
     * {@link #REGISTER_RETRY_INITIAL_DELAY_SECONDS} 起退避（最大
     * {@link #REGISTER_RETRY_MAX_DELAY_SECONDS}），由 {@link #retryExecutor}
     * 调度下一次尝试，不再一次性放弃——Redis 抖动 / 服务发现短暂不可用不应让
     * 实例整个生命周期掉出存活聚合。</p>
     */
    private void attemptRegister() {
        try {
            Discovery discovery = buildRegistration();
            discoveryService.registerService(SOCKET_SERVICE_PATH, discovery);
            registeredDiscovery = discovery;
            registered = true;
            retryIntervalSec.set(0);
            lastRegisterError.set(null);
            stopRetry();
            startHeartbeat();
            log.info("[Socket注册] Socket实例已注册到服务发现: path={}, id={}, serverId={}, url={}",
                    SOCKET_SERVICE_PATH, discovery.getId(), discovery.getServerId(),
                    discovery.getMetadata().get(METADATA_SVC_URL));
        } catch (Exception e) {
            registered = false;
            lastRegisterError.set(e.getMessage());
            int attempt = retryIntervalSec.incrementAndGet();
            if (registerRetryMaxAttempts > 0 && attempt >= registerRetryMaxAttempts) {
                log.warn("[Socket注册] Socket实例注册失败且已达重试上限({}), 放弃后续重试: {}",
                        registerRetryMaxAttempts, e.getMessage());
                stopRetry();
                return;
            }
            long delay = Math.min(REGISTER_RETRY_INITIAL_DELAY_SECONDS * attempt,
                    REGISTER_RETRY_MAX_DELAY_SECONDS);
            scheduleRetry(delay);
            log.warn("[Socket注册] Socket实例注册失败(第{}次), {}秒后重试: {}",
                    attempt, delay, e.getMessage());
        }
    }

    /**
     * 调度下一次注册尝试。
     *
     * @param delaySeconds 延迟秒数
     */
    private void scheduleRetry(long delaySeconds) {
        if (retryExecutor == null || retryExecutor.isShutdown()) {
            retryExecutor = new java.util.concurrent.ScheduledThreadPoolExecutor(1, r -> {
                Thread thread = new Thread(r, "socket-instance-register-retry");
                thread.setDaemon(true);
                return thread;
            });
        }
        retryExecutor.schedule(this::attemptRegister, delaySeconds, TimeUnit.SECONDS);
    }

    /**
     * 停止重试调度（注册成功后或停机时调用）。
     */
    private void stopRetry() {
        ScheduledExecutorService executor = retryExecutor;
        retryExecutor = null;
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    /**
     * 停机时把本实例的 Socket 服务地址从服务发现摘除。
     *
     * <p>先停心跳再摘除，避免摘除后又被心跳重新注册；按注册时的同一实例身份
     * （serverId = md5(host+port)）反注册，不会误删其它实例。反注册失败的残留
     * 由服务发现后端的 TTL/心跳超时自行剔除。</p>
     */
    @EventListener(ContextClosedEvent.class)
    public void unregisterSelf() {
        if (!registered) {
            return;
        }
        stopHeartbeat();
        stopRetry();
        try {
            Discovery target = registeredDiscovery;
            if (target != null) {
                discoveryService.unregisterService(SOCKET_SERVICE_PATH, target);
                log.info("[Socket注册] Socket实例已从服务发现摘除: url={}",
                        target.getMetadata().get(METADATA_SVC_URL));
            }
        } catch (Exception e) {
            log.warn("[Socket注册] Socket实例反注册失败（节点下线后由心跳剔除）: {}", e.getMessage());
        } finally {
            registered = false;
            registeredDiscovery = null;
        }
    }

    /**
     * 构建本实例的注册信息。
     *
     * <p>地址解析与设置同步（写库兜底值）共用 {@link SocketAddressUtils} 口径；
     * serverId 取 {@code md5(svcHost + svcPort)} 地址指纹，是聚合去重与摘除匹配的键。</p>
     *
     * @return 注册信息
     */
    private Discovery buildRegistration() {
        String svcHost = SocketAddressUtils.resolvePublishHost(socketPublishHost, socketHost);
        int svcPort = SocketAddressUtils.resolvePublishPort(socketPublishPort, socketPort);
        String svcUrl = SocketAddressUtils.resolvePublishUrl(socketPublicUrl, socketPublishHost,
                socketHost, socketPublishPort, socketPort);
        return Discovery.builder()
                .id(instanceId)
                .serverId(DigestUtils.md5(svcHost + svcPort))
                .host(svcHost)
                .port(svcPort)
                .metadata(Map.of(
                        METADATA_SVC_HOST, svcHost,
                        METADATA_SVC_PORT, String.valueOf(svcPort),
                        METADATA_SVC_URL, svcUrl))
                .build();
    }

    /**
     * 解析注册实例身份：优先应用 UUID（与框架自节点注册一致），失败时退回随机 UUID。
     *
     * @return 实例身份
     */
    private String resolveInstanceId() {
        try {
            String applicationUuid = Project.getInstance().calcApplicationUuid();
            if (StringUtils.isNotBlank(applicationUuid)) {
                return applicationUuid;
            }
        } catch (Exception e) {
            log.debug("[Socket注册] 获取应用UUID失败，改用随机实例ID: {}", e.getMessage());
        }
        return UUID.randomUUID().toString();
    }

    /**
     * 启动心跳续期：带 TTL 的服务发现后端（如 Redis，注册记录 90 秒过期）要求调用方
     * 按固定间隔重写注册记录，停止心跳后记录自然过期，进程崩溃时也不会残留死实例。
     */
    private void startHeartbeat() {
        if (heartbeatExecutor != null) {
            return;
        }
        ScheduledExecutorService executor = new java.util.concurrent.ScheduledThreadPoolExecutor(1, r -> {
            Thread thread = new Thread(r, "socket-instance-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
        heartbeatExecutor = executor;
        executor.scheduleWithFixedDelay(this::renewRegistration,
                heartbeatIntervalSeconds, heartbeatIntervalSeconds, TimeUnit.SECONDS);
    }

    /**
     * 心跳续期：先摘除旧记录再重注册。
     *
     * <p>对 Redis 等带 TTL 的后端等于重置存活时间；对本地缓存实现先删后加，
     * 避免同一实例在缓存列表里反复追加。摘除与重注册之间的空窗极短（微秒级），
     * 期间聚合端按设计回落数据库兜底值。连续失败说明注册已丢失或后端不可用，
     * 转交重试调度（会重新发起点到点的续期注册），避免实例掉出存活聚合。</p>
     */
    private void renewRegistration() {
        if (!registered) {
            return;
        }
        try {
            Discovery discovery = buildRegistration();
            discoveryService.unregisterService(SOCKET_SERVICE_PATH, discovery);
            discoveryService.registerService(SOCKET_SERVICE_PATH, discovery);
            registeredDiscovery = discovery;
            retryIntervalSec.set(0);
        } catch (Exception e) {
            log.debug("[Socket注册] Socket实例心跳续期失败: {}", e.getMessage());
            registered = false;
            int attempt = retryIntervalSec.incrementAndGet();
            if (registerRetryMaxAttempts > 0 && attempt >= registerRetryMaxAttempts) {
                log.warn("[Socket注册] Socket实例心跳续期失败且达重试上限({}), 放弃后续重试: {}",
                        registerRetryMaxAttempts, e.getMessage());
                stopRetry();
                return;
            }
            long delay = Math.min(REGISTER_RETRY_INITIAL_DELAY_SECONDS * attempt,
                    REGISTER_RETRY_MAX_DELAY_SECONDS);
            scheduleRetry(delay);
            log.warn("[Socket注册] Socket实例心跳续期失败, {}秒后重试注册: {}", delay, e.getMessage());
        }
    }

    /**
     * 停止心跳续期。
     */
    private void stopHeartbeat() {
        ScheduledExecutorService executor = heartbeatExecutor;
        heartbeatExecutor = null;
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    /**
     * 解析当前存活实例聚合快照（地址集合 + 最近注册错误）。
     *
     * @return 聚合快照；查询失败或无存活实例时地址为空集合
     */
    public SocketAggregate resolveAggregate() {
        Set<String> urls = resolveAliveSocketUrls();
        return new SocketAggregate(Collections.unmodifiableSet(urls), lastRegisterError.get());
    }

    /**
     * 解析当前存活的 Socket 实例对外地址列表。
     *
     * <p>查询成功且有存活实例时刷新粘性快照并原样返回；查询为空或失败时，若处于
     * {@link #discoveryStickySeconds} 粘性窗口内则返回最近一次非空快照，把服务发现
     * 短暂抖动挡在展示层之外，窗口过后才如实回落空集（设置端转数据库兜底值）。</p>
     *
     * @return 存活实例地址集合；无存活实例、查询失败或粘性窗口已过返回空集合
     */
    public Set<String> resolveAliveSocketUrls() {
        List<SocketInstanceDetail> details = queryAliveSocketInstances();
        if (!details.isEmpty()) {
            Set<String> urls = new LinkedHashSet<>(details.size());
            for (SocketInstanceDetail detail : details) {
                urls.add(detail.url());
            }
            lastAliveSnapshot = urls;
            lastInstanceDetailSnapshot = details;
            lastAliveSnapshotAtMillis = System.currentTimeMillis();
            return urls;
        }
        if (discoveryStickySeconds > 0 && lastAliveSnapshotAtMillis > 0) {
            long elapsed = System.currentTimeMillis() - lastAliveSnapshotAtMillis;
            if (elapsed <= discoveryStickySeconds * 1000L) {
                log.debug("[Socket注册] 存活聚合为空, 命中{}秒粘性窗口, 回退最近一次快照({}个地址)",
                        discoveryStickySeconds, lastAliveSnapshot.size());
                return lastAliveSnapshot;
            }
        }
        return Collections.emptySet();
    }

    /**
     * 解析当前存活 Socket 实例明细快照（只读列表 + 最近注册错误）。
     *
     * <p>取数与 {@link #resolveAliveSocketUrls()} 同一查询源与同一粘性时钟：查询成功且
     * 非空时同时刷新地址聚合快照与明细快照；查询为空或失败时，若处于
     * {@link #discoveryStickySeconds} 粘性窗口内则返回最近一次非空明细快照，把服务发现
     * 短暂抖动挡在展示层之外，窗口过后才如实回落空列表。</p>
     *
     * @return 明细快照；无存活实例、查询失败或粘性窗口已过为空列表
     */
    public SocketInstances resolveInstanceDetails() {
        List<SocketInstanceDetail> details = queryAliveSocketInstances();
        if (!details.isEmpty()) {
            Set<String> urls = new LinkedHashSet<>(details.size());
            for (SocketInstanceDetail detail : details) {
                urls.add(detail.url());
            }
            lastAliveSnapshot = urls;
            lastInstanceDetailSnapshot = details;
            lastAliveSnapshotAtMillis = System.currentTimeMillis();
            return new SocketInstances(Collections.unmodifiableList(details), lastRegisterError.get());
        }
        if (discoveryStickySeconds > 0 && lastAliveSnapshotAtMillis > 0
                && lastInstanceDetailSnapshot != null) {
            long elapsed = System.currentTimeMillis() - lastAliveSnapshotAtMillis;
            if (elapsed <= discoveryStickySeconds * 1000L) {
                log.debug("[Socket注册] 存活明细为空, 命中{}秒粘性窗口, 回退最近一次快照({}个实例)",
                        discoveryStickySeconds, lastInstanceDetailSnapshot.size());
                return new SocketInstances(Collections.unmodifiableList(lastInstanceDetailSnapshot),
                        lastRegisterError.get());
            }
        }
        return SocketInstances.empty();
    }

    /**
     * 直接查询服务发现中的存活 Socket 实例明细（不做粘性回退）。
     *
     * <p>一次 {@code getDiscoveryAll} 查询同时投影出明细列表与对外地址集合，
     * 地址列表仍由明细回退解析；查询失败返回空列表。</p>
     *
     * @return 存活实例明细列表；无存活实例或查询失败为空列表
     */
    private List<SocketInstanceDetail> queryAliveSocketInstances() {
        try {
            Set<Discovery> all = discoveryService.getDiscoveryAll(SOCKET_SERVICE_PATH);
            if (CollectionUtils.isEmpty(all)) {
                return Collections.emptyList();
            }
            List<SocketInstanceDetail> details = new ArrayList<>(all.size());
            for (Discovery item : all) {
                if (item == null) {
                    continue;
                }
                String url = resolveInstanceUrl(item);
                if (StringUtils.isBlank(url)) {
                    // 无法解析对外地址的实例不进存活明细（与地址聚合同口径）
                    continue;
                }
                details.add(toInstanceDetail(item, url));
            }
            return details;
        } catch (Exception e) {
            log.debug("[Socket注册] 查询存活Socket实例明细失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 把注册实例投影为只读明细。
     *
     * @param discovery 注册实例
     * @param url       已解析的对外地址
     * @return 明细视图
     */
    private SocketInstanceDetail toInstanceDetail(Discovery discovery, String url) {
        Map<String, String> metadata = discovery.getMetadata();
        return new SocketInstanceDetail(
                discovery.getId(),
                discovery.getServerId(),
                discovery.getScatterId(),
                discovery.getProtocol(),
                discovery.getTimeout(),
                discovery.getWeight(),
                discovery.getHost(),
                discovery.getPort(),
                discovery.getEnv(),
                metadata == null ? Collections.emptyMap() : Collections.unmodifiableMap(metadata),
                url);
    }

    /**
     * 解析单个注册实例的对外地址。
     *
     * <p>优先取注册元数据里的 {@code svcUrl}（保留显式 https / 域名发布地址），
     * 回退按 {@code svcHost:svcPort} 拼 {@code http://} 地址。</p>
     *
     * @param discovery 注册实例
     * @return 对外地址；无法解析返回 null
     */
    private String resolveInstanceUrl(Discovery discovery) {
        if (discovery == null) {
            return null;
        }
        Map<String, String> metadata = discovery.getMetadata();
        if (metadata != null && StringUtils.isNotBlank(metadata.get(METADATA_SVC_URL))) {
            return metadata.get(METADATA_SVC_URL).trim();
        }
        String host = metadata != null ? metadata.get(METADATA_SVC_HOST) : null;
        int port = parsePort(metadata != null ? metadata.get(METADATA_SVC_PORT) : null);
        if (StringUtils.isBlank(host)) {
            host = discovery.getHost();
        }
        if (port <= 0) {
            port = discovery.getPort();
        }
        if (StringUtils.isBlank(host) || port <= 0) {
            return null;
        }
        return String.format("http://%s:%d", host, port);
    }

    /**
     * 解析端口号。
     *
     * @param value 端口字符串
     * @return 端口；无效返回 -1
     */
    private int parsePort(String value) {
        if (StringUtils.isBlank(value)) {
            return -1;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
