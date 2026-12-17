package com.chua.starter.scatter.support.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * scatter 组网配置项（前缀 {@code plugin.scatter}，与其它 starter 的 {@code plugin.*} 约定一致）。
 *
 * <p><b>前缀说明（2026-12-01 起）</b>：实际配置键一律为 {@code plugin.scatter.*}，
 * 例如 {@code plugin.scatter.enabled}、{@code plugin.scatter.port}；旧 {@code scatter} 前缀不再读取。</p>
 *
 * <p>所有一等配置项均可覆盖，未配置时回落到框架缺省值。完整 YAML 示例：</p>
 *
 * <pre>{@code
 * spring:
 *   application:
 *     name: demo-service
 * server:
 *   port: 8080                    # 业务端口：self-balance 转发的目标端口，不是组网端口
 * plugin:
 *   scatter:
 *     enabled: true               # 总开关，缺省 true（不配置也装配；显式 false 才零装配）
 *     protocol: tcp               # 组网协议：tcp / udp，缺省 tcp
 *     # port: 9700                # 组网监听端口；缺省 server.port + 12345，自动发现要求各节点一致
 *     group: default              # 组网范围（scatterId），同组节点互相同步
 *     service-path: /demo-service # 服务分组（发现路径），缺省 /{spring.application.name}
 *     seeds:                      # 种子地址（指向对端组网端口）；非空即 seed 引导模式
 *       - 10.0.0.10:9700
 *       - 10.0.0.11:9700
 *     # subnet: 192.168.50.0/24   # tcp 自动发现的扫描网段；不配默认本机同网段
 *     self-balance: true          # self-balance 反向代理 Filter，缺省 true
 *     balance-strategy: weight    # weight / random / round
 * }</pre>
 *
 * <p>发现模式按以下优先级自动选择（见 utils {@code ScatterBuilder#buildDiscovery()}）：</p>
 * <ol>
 *   <li>{@code seeds} 非空 → <b>seed 引导模式</b>：只与 seed 同步成员表、seed 扩散、最小
 *       nodeId 选举，不扫网段（跨网段 / 跨机房首选）；</li>
 *   <li>配置了 {@code dns-zone} → <b>DNS 服务发现</b>：以 SRV/A/TXT 记录承载节点表，
 *       三种提供商（解析器 / 内嵌服务端 / 云记录管理器）按 {@code dns-resolver-name}、
 *       {@code dns-server-name}、{@code dns-publisher-name} 从 DNS 门户取用；</li>
 *   <li>{@code auto-discovery=true} 且 {@code protocol=udp} → <b>多播 + 广播宣告</b>：每轮向
 *       255.255.255.255 与多播组 239.255.0.1 宣告成员表，不逐台探测；</li>
 *   <li>{@code auto-discovery=true} 且 {@code protocol=tcp}（默认）→ <b>网段 gossip 扫描</b>：
 *       对 {@code subnet}（缺省本机同网段，如 192.168.1.0/24）内所有地址的同一
 *       {@code plugin.scatter.port} 做 gossip 同步试探，连不上的地址超时跳过；</li>
 *   <li>{@code auto-discovery=false} 且无 {@code seeds} → 独立节点，不发现对端。</li>
 * </ol>
 *
 * <p>注意：自动发现要求各节点使用<b>固定且一致</b>的组网端口；未配置 {@code plugin.scatter.port} 时
 * 缺省取「业务端口 + 12345」（同应用各实例通常同端口，因此可自动组网）；若推导值越界则回退
 * 空闲端口并告警（此时各实例端口不一致，自动发现会失效，应显式配置）。</p>
 *
 * @author CH
 * @since 4.0.0.51
 */
@Data
@ConfigurationProperties(prefix = ScatterProperties.PREFIX)
public class ScatterProperties {

    /**
     * 配置前缀（与其它 starter 的 plugin.* 约定一致）。
     */
    public static final String PREFIX = "plugin.scatter";

    /**
     * 总开关：缺省 {@code true}（不配置也装配，条件注解 {@code matchIfMissing=true}）；
     * 显式 {@code false} 时零装配、零副作用——不监听组网端口、不注册任何 Bean、不建组网连接。
     *
     * <p>示例：{@code plugin.scatter.enabled=false}</p>
     */
    private boolean enabled = true;

    /**
     * 组网协议：{@code tcp} / {@code udp}，缺省 {@code tcp}。
     *
     * <ul>
     *   <li>{@code tcp}：帧协议承载（4 字节长度头 + ScatterFrame，短连接一请求一响应，
     *       单帧上限 16MB），可靠、有序，生产建议；</li>
     *   <li>{@code udp}：数据报承载（无连接、不保证送达）；自动发现走多播 + 广播宣告，
     *       适合局域网零配置快速组网，但跨网段 / 丢包环境下成员同步不稳定。</li>
     * </ul>
     *
     * <p>示例：{@code plugin.scatter.protocol=udp}</p>
     */
    private String protocol = "tcp";

    /**
     * 组网监听端口（控制面端口，只承载 scatter 帧，无 HTTP）。
     *
     * <p>&le;0（缺省）时由 starter 按 <b>{@code server.port + 12345}</b> 推导；同应用各实例
     * 业务端口通常一致，因此缺省即可自动组网。推导值越界（&gt;65535）时回退空闲端口并告警，
     * 此时各实例端口不一致、自动发现会失效，必须显式配置。</p>
     *
     * <p>自动发现要求各节点端口<b>固定且一致</b>：tcp 模式按该端口扫网段，udp 模式向该端口
     * 宣告。{@code seeds} 指向的也是这个端口（不是 {@code server.port}）。</p>
     *
     * <p>示例：{@code plugin.scatter.port=9700}</p>
     */
    private int port = 0;

    /**
     * 组网绑定地址；缺省取工程探测到的本机地址（{@code Project.applicationHost}），
     * 仍取不到时回落 {@code 127.0.0.1}。
     *
     * <p>多网卡 / 容器环境建议显式指定为本机对内可达的 IPv4（组网服务端绑定该地址）；
     * 绑全部网卡用 {@code 0.0.0.0}。</p>
     *
     * <p>示例：{@code plugin.scatter.host=10.0.0.10}</p>
     */
    private String host;

    /**
     * 对外通告地址；缺省与 {@code host} 一致。
     *
     * <p>绑定地址与「对端实际能连到的地址」不同时配置（NAT、端口映射、容器 published 地址、
     * 多网卡选外部网卡）。该地址写入成员表，供对端回连组网端口与拼转发地址。</p>
     *
     * <p>示例：本机绑定 {@code 0.0.0.0}、对外是 {@code 10.0.0.10} 时：
     * {@code plugin.scatter.host=0.0.0.0}、{@code plugin.scatter.announce-host=10.0.0.10}。</p>
     */
    private String announceHost;

    /**
     * 节点唯一标识；缺省 {@code {spring.application.name}@{announceHost}:{port}}。
     *
     * <p>组网 self 条目的 {@code serverId} 与之同值；业务端点条目的 {@code serverId} 为
     * {@code nodeId + ":http"}。集群内必须唯一，重名节点的成员表会互相覆盖。</p>
     *
     * <p>示例：{@code plugin.scatter.node-id=demo-service@10.0.0.10:9700}</p>
     */
    private String nodeId;

    /**
     * 服务分组（发现路径）；缺省 {@code /{spring.application.name}}，自动补前导 {@code /}。
     *
     * <p>同 {@code servicePath} + 同 {@code group} 的节点互为同一个服务池；self-balance
     * Filter 只从该路径的成员里选转发目标。不同服务用不同 path 隔离。</p>
     *
     * <p>示例：{@code plugin.scatter.service-path=/demo-service}</p>
     */
    private String servicePath;

    /**
     * 组网范围（scatterId）；同组节点互相同步成员与负载，缺省 {@code default}。
     *
     * <p>不同 group 的节点即使端口互通也不会合并成员表，可用于同一批主机上划分多套隔离集群。</p>
     *
     * <p>示例：{@code plugin.scatter.group=order-cluster}</p>
     */
    private String group = "default";

    /**
     * 业务上下文路径；缺省取 {@code server.servlet.context-path}。
     *
     * <p>登记进业务端点 metadata（{@code context-path} 键），供对端拼转发地址；
     * 两节点 context-path 不一致会导致转发 404，此时用本项显式统一。</p>
     *
     * <p>示例：{@code plugin.scatter.context-path=/api}</p>
     */
    private String contextPath;

    /**
     * 种子地址列表（{@code host:port}，指向对端<b>组网端口</b>）；非空即进入 seed 引导模式
     * （优先于自动发现）。
     *
     * <p>seed 模式下节点只与 seed 同步成员表、经 seed 扩散、参与最小 nodeId 选举，不扫网段，
     * 适合跨网段 / 跨机房。首个引导节点 {@code seeds} 留空即可。</p>
     *
     * <p>示例（B 节点指向 A 的组网端口入网）：</p>
     * <pre>{@code
     * scatter:
     *   seeds:
     *     - 10.0.0.10:9700
     * }</pre>
     */
    private List<String> seeds = new ArrayList<>();

    /**
     * 子网过滤（CIDR），仅 tcp 自动发现使用；缺省取本机非回环 IPv4 所在网段
     * （如 {@code 192.168.1.0/24}，推断失败则告警并跳过扫描）。
     *
     * <p>网段内所有地址都会被按 {@code plugin.scatter.port} 构造节点做 gossip 试探，连不上的地址
     * 每轮超时跳过；网段很大时建议显式收窄，减少无效试探。udp 模式不使用本项（走多播/广播）。</p>
     *
     * <p>示例：{@code plugin.scatter.subnet=192.168.50.0/24}</p>
     */
    private String subnet;

    /**
     * DNS 服务发现的 zone 域名（如 {@code scatter.local}）；非空即进入 DNS 发现模式，
     * 优先级高于 udp/tcp 自动发现。
     *
     * <p>节点把自身登记为 SRV（{@code _scatter-<group>._tcp.<zone>}）+ A + TXT，
     * 再按 SRV 解析同组节点。至少需要一条发布通道（{@code dns-server-name} 内嵌服务端
     * 或 {@code dns-publisher-name} 云 DNS）；都没有时本节点只读不写（观察者模式）。</p>
     *
     * <p>示例：{@code plugin.scatter.dns-zone=scatter.local}</p>
     */
    private String dnsZone;

    /**
     * DNS 解析器定向查询的服务器地址（{@code host} 或 {@code host:port}，
     * 如 {@code 127.0.0.1:5353}）；留空走宿主系统解析链路。
     *
     * <p>按名自建内嵌服务端（{@code dns-server-name}）时会自动指向该服务端，无需填写。</p>
     *
     * <p>示例：{@code plugin.scatter.dns-server-address=10.0.0.10:53}</p>
     */
    private String dnsServerAddress;

    /**
     * DNS 解析器 SPI 名：{@code jndi}（缺省，零依赖）或 {@code dnsjava}
     * （引入 {@code utils-support-dns-starter} 后可用；EDNS(0) 与大 TXT 更稳）。
     *
     * <p>示例：{@code plugin.scatter.dns-resolver-name=dnsjava}</p>
     */
    private String dnsResolverName = "jndi";

    /**
     * 内嵌 DNS 服务端 SPI 名：{@code simple}（零依赖，UDP）或 {@code dnsjava}
     * （UDP+TCP+EDNS）；留空则不创建（由宿主注入实例或改用云 DNS）。
     *
     * <p>本 starter 只创建并启动该服务端，绑定端口见 {@code dns-server-port}。</p>
     *
     * <p>示例：{@code plugin.scatter.dns-server-name=dnsjava}</p>
     */
    private String dnsServerName;

    /**
     * 云 DNS 记录管理器 SPI 名（如 {@code cloudflare}）；留空则不创建。
     *
     * <p>与 {@code dns-server-name} 二选一：内嵌服务端优先。云 DNS 需要宿主另外引入对应实现。</p>
     *
     * <p>示例：{@code plugin.scatter.dns-publisher-name=cloudflare}</p>
     */
    private String dnsPublisherName;

    /**
     * 按名创建内嵌 DNS 服务端时的监听端口，缺省 {@code 53}。
     *
     * <p>标准 DNS 端口需要管理员权限；测试或非特权环境改为 {@code 5353} 等高位端口，
     * 并让各节点 {@code dns-server-address} 指向它。</p>
     *
     * <p>示例：{@code plugin.scatter.dns-server-port=5353}</p>
     */
    private int dnsServerPort = 53;

    /**
     * DNS 发现模式下自身记录的 TTL（秒），缺省 {@code 30}。
     *
     * <p>内嵌服务端场景每轮发现都会刷新自身记录；TTL 只影响对端缓存时间。</p>
     *
     * <p>示例：{@code plugin.scatter.dns-ttl=60}</p>
     */
    private int dnsTtl = 30;

    /**
     * 是否开启自动发现，缺省 {@code true}。与 {@code seeds} 二选一，{@code seeds} 非空时优先
     * seed 模式。
     *
     * <ul>
     *   <li>{@code true} + {@code protocol=tcp}：网段 gossip 扫描（见 {@code subnet}）；</li>
     *   <li>{@code true} + {@code protocol=udp}：多播 + 广播宣告；</li>
     *   <li>{@code false} 且无 {@code seeds}：退化为独立节点，不发现对端（仅登记自身）。</li>
     * </ul>
     *
     * <p>示例：固定用 seed 引导时 {@code plugin.scatter.auto-discovery=false} + {@code plugin.scatter.seeds=...}。</p>
     */
    private boolean autoDiscovery = true;

    /**
     * 自动发现周期（毫秒）；&le;0 用 utils 层缺省值 {@code 30000}（30 秒一轮）。
     *
     * <p>tcp gossip 模式入网前 3 轮全量探测，之后每 3 轮做一次全量、其余轮次随机选
     * {@code gossipTargetCount}（缺省 4）个节点交换成员表。</p>
     *
     * <p>示例：{@code plugin.scatter.auto-discovery-interval=15000}</p>
     */
    private long autoDiscoveryInterval = 0;

    /**
     * 心跳周期（毫秒）；&le;0 用 utils 层缺省值 {@code 30000}。
     *
     * <p>心跳连续失败 {@code fail-remove-count} 次后，对端把本节点从成员表剔除。</p>
     *
     * <p>示例：{@code plugin.scatter.heartbeat-interval=10000}</p>
     */
    private long heartbeatInterval = 0;

    /**
     * 心跳连续失败多少次后剔除节点；&le;0 用 utils 层缺省值 {@code 3}。
     *
     * <p>调小可加快摘除死节点，但网络抖动时容易误剔；调大更稳但摘除更慢。</p>
     *
     * <p>示例：{@code plugin.scatter.fail-remove-count=5}</p>
     */
    private int failRemoveCount = 0;

    /**
     * 网络 / 同步超时（毫秒）；&le;0 用 utils 层缺省值 {@code 2000}。
     *
     * <p>tcp gossip 试探、udp 宣告等待、seed 同步共用该超时；高延迟链路适当调大。</p>
     *
     * <p>示例：{@code plugin.scatter.timeout-millis=5000}</p>
     */
    private long timeoutMillis = 0;

    /**
     * 是否持久化成员表；Spring 宿主缺省 {@code false}（utils 层原始缺省为 {@code true}，
     * 这里按宿主形态改为无状态：重启后靠重新发现 / seed 重建成员表）。
     *
     * <p>节点地址固定、重启后希望立即拿到上次成员表（跳过发现等待）时再开启。</p>
     *
     * <p>示例：{@code plugin.scatter.persistence-enabled=true}</p>
     */
    private boolean persistenceEnabled = false;

    /**
     * 成员表持久化文件路径；仅 {@code persistence-enabled=true} 时生效。
     * 未配置时用 utils 层缺省文件名 {@code .scatter-nodes.json}（落在进程工作目录）。
     *
     * <p>示例：{@code plugin.scatter.persistence-file=/var/lib/demo/scatter-nodes.json}</p>
     */
    private String persistenceFile;

    /**
     * self-balance Filter 开关；缺省 {@code true}。开启后本节点收到请求时按负载均衡选中
     * 其它实例则反向代理转发，选中自己 / 池内仅自己 / 命中跳过条件时本地放行。
     *
     * <p>只需要组网与成员发现、不要自动转发时设为 {@code false}（不注册 Filter）。</p>
     *
     * <p>示例：{@code plugin.scatter.self-balance=false}</p>
     */
    private boolean selfBalance = true;

    /**
     * self-balance 负载均衡策略：{@code weight} / {@code random} / {@code round}，
     * 缺省 {@code weight}；也可指向自定义 {@code LoadBalance} SPI 名。
     *
     * <p>注意：本 starter 登记的业务端点固定 {@code weight=1.0}；{@code weight} 策略语义是
     * 「选中即权重减半」，长程分布近均匀。</p>
     *
     * <p>示例：{@code plugin.scatter.balance-strategy=round}</p>
     */
    private String balanceStrategy = "weight";

    /**
     * 转发请求体大小上限（字节），超过则放弃转发、本地放行；&le;0 表示不限制。
     * 缺省 {@code 10485760}（10MB）。
     *
     * <p>大文件上传本就不走转发（multipart 命中跳过条件），该上限兜底其它大请求体；
     * 需要转发更大请求体时调大，同时注意下游容器自身的请求体限制。</p>
     *
     * <p>示例：{@code plugin.scatter.max-forward-body-bytes=20971520}（20MB）</p>
     */
    private long maxForwardBodyBytes = 10L * 1024 * 1024;

    /**
     * self-balance Filter 注册顺序（值越小越靠前），缺省 {@code 0}。
     *
     * <p>需要在其它 Filter（如鉴权、编码）之前抢先转发时调成负值；需要在某些 Filter
     * 之后转发时调大。Filter 链与跳过条件见 {@code SelfBalanceFilter}。</p>
     *
     * <p>示例：{@code plugin.scatter.filter-order=-100}</p>
     */
    private int filterOrder = 0;

    /**
     * 控制面共享令牌（HMAC 鉴权）；非空时对组网帧签名/验签，令牌不一致的节点互相拒绝。
     *
     * <p>缺省空：不启用鉴权。同一 group 的所有节点必须配置相同令牌。</p>
     *
     * <p>示例：{@code plugin.scatter.auth-token=change-me}</p>
     */
    private String authToken;

    /**
     * 流式转发开关：缺省 {@code true}。开启后响应体以流中继（收到响应头即回写、
     * 逐块透传），适用于 SSE / NDJSON 与大响应体，不再整段读入内存；
     * 关闭后一切走整段快照（原行为）。
     *
     * <p>流式下失败转移只发生在响应头尚未交付时；响应头已回写后中途断流
     * 直接关流收口，不再重试其它实例（避免重复交付）。</p>
     *
     * <p>示例：{@code plugin.scatter.forward-streaming=false}</p>
     */
    private boolean forwardStreaming = true;

    /**
     * 转发连接/读取超时（毫秒）；&le;0 用 utils HTTP 缺省（30 秒）。
     *
     * <p>示例：{@code plugin.scatter.forward-timeout-millis=5000}</p>
     */
    private long forwardTimeoutMillis = 0;

    /**
     * 转发失败后的最大重试次数：依次尝试服务池内其它 HTTP 实例；{@code 0} = 不重试
     * （保持原语义：失败直接本地兜底）。
     *
     * <p>示例：{@code plugin.scatter.forward-retries=2}</p>
     */
    private int forwardRetries = 0;

    /**
     * 转发熔断阈值：某实例连续失败达到该次数后临时移出候选；&le;0 关闭熔断。
     *
     * <p>示例：{@code plugin.scatter.forward-breaker-threshold=3}</p>
     */
    private int forwardBreakerThreshold = 0;

    /**
     * 熔断冷却时长（毫秒）：冷却结束后允许一次探测，成功即恢复；缺省 {@code 30000}。
     *
     * <p>示例：{@code plugin.scatter.forward-breaker-cooldown-millis=15000}</p>
     */
    private long forwardBreakerCooldownMillis = 30000;

    /**
     * 永远不参与转发的路径前缀（命中即本地处理，跳过原因 {@code path-excluded}）。
     *
     * <p>示例：{@code plugin.scatter.forward-exclude-prefixes: [/actuator, /admin]}</p>
     */
    private List<String> forwardExcludePrefixes = new ArrayList<>();

    /**
     * 业务端点附加元数据：随 {@code registerService} 写入服务表，供路由/金丝雀匹配
     * （如 {@code version: v2}、{@code zone: bj}）。
     *
     * <p>示例：{@code plugin.scatter.metadata.version=v2}</p>
     */
    private Map<String, String> metadata = new LinkedHashMap<>();

    /**
     * 元数据路由键：请求携带 {@link #routingHeader} 且该键非空时，只在
     * {@code metadata[键]==请求头值} 的业务实例中选择（可按版本做金丝雀分流）。
     *
     * <p>示例：{@code plugin.scatter.routing-metadata-key=version}</p>
     */
    private String routingMetadataKey;

    /**
     * 元数据路由请求头名，缺省 {@code X-Scatter-Route}；请求头值用于匹配
     * {@link #routingMetadataKey} 对应的元数据值。
     */
    private String routingHeader = "X-Scatter-Route";

    /**
     * 元数据路由未命中时的回退：{@code false}（缺省）= 本地处理并记 {@code route-miss}；
     * {@code true} = 回退到普通负载均衡。
     */
    private boolean routingFallbackNormal = false;

    /**
     * 管理面配置（只读状态端点 + 成员事件桥），缺省关闭。
     *
     * <p>示例：{@code plugin.scatter.management.enabled=true}</p>
     */
    private Management management = new Management();

    /**
     * 跨节点聚合配置：从本节点视角逐台拉取对端 {@code /scatter/status} 与 {@code /scatter/health}。
     *
     * <p>缺省关闭：聚合端点 {@code GET /scatter/cluster} 不装配。开启后按组网成员的
     * 业务端点（protocol=http）拼 {@code http://host:port/context-path/scatter/status}，
     * 本节点直读不发 HTTP，对端失败显式标 {@code unreachable} 并保留原因，不伪造数据。</p>
     *
     * <p>示例：{@code plugin.scatter.cluster.enabled=true}</p>
     */
    private Cluster cluster = new Cluster();

    /**
     * 管理面配置：只读端点与成员事件桥的开关。
     *
     * <p>{@code enabled=true} 时在 Servlet Web 宿主上暴露
     * {@code GET /scatter/status}、{@code /scatter/members}、{@code /scatter/pool}
     * 三个只读端点，并订阅成员变更事件；缺省 {@code true}，显式 {@code false} 才零装配。</p>
     */
    @Data
    public static class Management {

        /**
         * 是否启用只读管理端点与成员事件桥，缺省 {@code true}（显式 {@code false} 才零装配）。
         */
        private boolean enabled = true;

        /**
         * 是否启用写操作端点（排空/恢复、策略热切换、权重调整），缺省 {@code false}。
         *
         * <p>仅当 {@code enabled=true} 且 {@code write-enabled=true} 时注册写端点；
         * 写操作只作用于本进程实例。</p>
         */
        private boolean writeEnabled = false;
    }

    /**
     * 跨节点聚合配置：逐台拉取对端管理面状态后汇总。
     */
    @Data
    public static class Cluster {

        /**
         * 是否启用跨节点聚合端点（{@code GET /scatter/cluster}），缺省 {@code false}。
         */
        private boolean enabled = false;

        /**
         * 单台对端拉取超时（毫秒）；&le;0 用缺省 {@code 3000}，上限 {@code 10000}。
         */
        private long timeoutMillis = 3000;
    }
}
