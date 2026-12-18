# spring-support-scatter-starter

**不配置也能组网**：本 starter 缺省开启（`plugin.scatter.enabled=true`，`matchIfMissing=true`），组网端口缺省按 `server.port + 12345` 推导，业务端点在启动时自动登记进服务池。宿主仅需引入依赖、不写任何 `plugin.scatter.*` 配置，即会监听组网端口、自动发现对端并登记自身业务端点；显式 `plugin.scatter.enabled=false` 才零装配。业务端口不同的多实例必须显式统一 `plugin.scatter.port`，否则推导口径不一致会互相发现不了。

把 utils 层 scatter 去中心化组网装配成 Spring Bean：各节点经**组网端口**（TCP/UDP 控制面，无 HTTP）自动同步成员表、选举引导节点；同时把本节点**业务 HTTP 端点**（`server.port`）作为服务实例登记进 scatter 服务表；并内置 **self-balance 反向代理 Filter**——请求到达本节点时按负载均衡从服务池选实例，选中其它节点就转发，选中自己（或池内仅自己）就本地放行。本模块是 `spring-support-parent-starter`（4.0.0.51）体系中的「scatter 组网」starter，基于 Spring Boot 4.x / Java 25 构建；组网、发现与转发能力全部来自 classpath 上的 `utils-support-common-starter`（经 `spring-support-common-starter` 传递引入），本模块只做装配与 Servlet 适配。流式转发缺省开启（响应头到达即交付并逐块中继，断流只关流不重试），跨节点聚合端点缺省关闭，开启后逐台拉取对端管理面并汇总。

## 1. 架构图

```mermaid
flowchart TB
    subgraph host["宿主应用（Spring Boot 4.x / Java 25）"]
        biz["业务 Controller / Filter 链"]
        subgraph mod["spring-support-scatter-starter"]
            cfg["ScatterConfiguration<br/>@ConditionalOnProperty plugin.scatter.enabled=true (matchIfMissing)"]
            spec["scatterNodeSpec（ScatterNodeSpec record）<br/>配置覆盖 → 缺省回落"]
            sc["Scatter（实际类型 ManagedScatter）<br/>close = LEAVE 广播 + stop"]
            f["SelfBalanceFilter<br/>FilterRegistrationBean /*"]
        end
    end
    subgraph utils["utils-support-common-starter（scatter 能力层）"]
        builder["ScatterBuilder.tcp() / udp()"]
        srv["ScatterTcpNodeServer / UdpScatterNodeServer<br/>组网端口承载 ScatterFrame"]
        disc["AbstractScatterDiscovery<br/>成员表同步 / 选举 / 心跳 / LEAVE"]
        http["HttpClientFactory（转发腿，HTTP）"]
    end
    peers["其它 scatter 节点（组网端口 tcp/udp）"]
    targets["其它节点业务端点 http://host:server.port"]

    biz --> f
    cfg --> spec
    cfg --> sc
    cfg --> f
    sc --> builder --> srv
    sc --> disc
    srv <-->|"REQ/PUSH/RESP/ACK/ELEC/DISC/LEAVE"| peers
    f -->|"getService(path, balance, http)"| disc
    f -->|"X-Scatter-Forwarded 转发"| targets
    f -.-> http
```

- **上游**：`spring-support-common-starter`（pom 中唯一编译依赖），提供 `Project`（本机地址/端口探测）并传递引入 `utils-support-common-starter`（`Scatter` / `ScatterBuilder` / `ScatterServiceDiscovery` / `HttpClientFactory` 所在，天然在 classpath 上）。
- **Servlet API**：`jakarta.servlet-api` 由父 POM 以 `provided` 继承（宿主容器提供实现），本模块 pom 不重复声明。因此 self-balance Filter 与管理端点仅适用于 **Servlet Web 宿主**（Tomcat / Jetty / Undertow）；WebFlux 宿主只能使用组网与发现能力（管理面装配另有 Servlet Web 条件门控）。
- **被依赖**：`spring-support-api-starter` 已引入本模块（宿主侧默认获得组网能力：`plugin.scatter.enabled` 缺省 `true`；显式 `false` 才零装配）。本模块不依赖 web / rpc / 缓存等上层 starter，也不感知任何注册中心。

## 2. 核心流程图：装配、转发与关闭

```mermaid
sequenceDiagram
    participant Boot as Spring Boot 启动
    participant Cfg as ScatterConfiguration
    participant SC as Scatter（ManagedScatter）
    participant D as ScatterServiceDiscovery
    participant P as 其它 scatter 节点
    participant F as SelfBalanceFilter
    participant H as HttpClientFactory

    Boot->>Cfg: AutoConfiguration.imports 实例化（plugin.scatter.enabled 缺省 true，显式 false 才不装配）
    Cfg->>Cfg: scatterNodeSpec：nodeId / servicePath / 端口等缺省回落
    Cfg->>SC: ScatterBuilder.tcp()/udp() … build() + start()（监听组网端口）
    SC->>P: gossip 同步成员表 / ELEC 选举 / DISC 宣告
    Cfg->>D: registerService(servicePath, 业务端点 protocol=http, port=server.port, serverId=nodeId:http)
    Note over F: 请求到达（urlPatterns /*）
    F->>D: getService(servicePath, balanceStrategy, "http")
    alt 选中其它实例
        F->>H: 剥离逐跳头 + X-Forwarded-* + X-Scatter-Forwarded，转发请求体
        H-->>F: 上游状态码/响应头/响应体回写
    else 选中自己 / 池内仅自己 / 命中跳过条件 / 转发异常
        F->>F: 本地放行 chain.doFilter
    end
    Note over SC: 容器关闭 close()
    SC->>P: LEAVE 广播（对端立即剔除本节点，不再向它转发）
    SC->>SC: stop() 释放组网端口
```

生命周期与转发要点（源码事实）：

- `ScatterConfiguration` 经 `META-INF/spring/...AutoConfiguration.imports` 注册，`@ConditionalOnProperty(prefix="plugin.scatter", name="enabled", havingValue="true", matchIfMissing=true)` 门控：**不配置即装配**；显式 `plugin.scatter.enabled=false` 时零装配、零副作用（不监听组网端口、不注册 Filter、不建任何 Bean）。
- `scatter` Bean `destroyMethod="close"`；`ManagedScatter.close()` **先向集群广播 LEAVE**（对端立即剔除本节点），再 `stop()` 释放组网端口——滚动重启时对端不会把请求转发到已停实例。
- **两组服务条目互不覆盖**：组网 self 条目 `serverId=nodeId`（protocol=tcp/udp，port=组网端口）由 scatter 启动时登记；业务端点由本模块另行 `registerService`，`serverId=nodeId+":http"`（protocol=http，port=server.port，metadata 携带 `context-path` / `node-id` / `self-balance`）。分开登记是因为 `updateService` 按 `serverId` 去重合并，同 ID 会互相覆盖。
- self-balance 选实例只按 `protocol=http` 过滤（`getService(path, strategy, "http")`），**永远不会把请求经组网端口转发给对端的 tcp/udp 控制面**。
- **为什么转发腿用 utils HttpClient 而不是 scatter 帧**：scatter 帧协议只有 7 种控制帧（REQ/PUSH/RESP/ACK/ELEC/DISC/LEAVE），全是成员表同步/选举/宣告/离网语义；且单帧上限 16MB、TCP 短连接一请求一响应、无流式分块；业务逻辑在**对端 Servlet HTTP 端点**里，帧到达对端后仍需回环 HTTP。转发腿选 `HttpClientFactory`（按 classpath 自动选择底层实现）是复用本层已有能力（R4），不是另造轮子。

## 3. 能力清单

| 能力域 | 关键类 | 入口/触发方式 |
|---|---|---|
| 配置绑定 | `ScatterProperties` | `plugin.scatter.` 前缀（`@ConfigurationProperties`，`PREFIX` 单源，旧 `scatter.*` 不再读取） |
| 装配编排 | `ScatterConfiguration` | `AutoConfiguration.imports`；`plugin.scatter.enabled`（缺省 `true`，显式 `false` 关闭）门控 |
| 节点规格推导 | `ScatterConfiguration#scatterNodeSpec`（`ScatterNodeSpec` record） | 一级配置覆盖 → `Project` / `server.*` 缺省回落，组网与 Filter 共享同一套 nodeId/serverId/端口口径 |
| 组网生命周期 | `ScatterConfiguration#scatter`（`ManagedScatter`，`destroyMethod=close`） | 启动 `build()+start()`；关闭先 `discovery().leave()` 再 `stop()` |
| 成员发现/同步/选举 | utils `AbstractScatterDiscovery` | 组网端口帧协议（gossip + 心跳 + ELEC 选举 + DISC 宣告 + LEAVE 离网） |
| 业务端点登记 | `ScatterConfiguration#scatter` 内 `registerService` | `protocol=http`、`port=server.port`、`uriSpec=servicePath`、metadata 带 context-path / node-id / owner-node-id / self-balance |
| self-balance 转发 | `SelfBalanceFilter` | `FilterRegistrationBean`，`urlPatterns=/*`，`plugin.scatter.self-balance=true`（缺省）开启 |
| 负载均衡选择 | `ScatterServiceDiscovery#getService(path, strategy, "http")` | `weight` / `random` / `round`（`plugin.scatter.balance-strategy`） |
| 转发执行 | utils `HttpClientFactory` | HTTP 反向代理：逐跳头剥离、`X-Forwarded-For/Proto/Host` 追加、请求/响应体透传；流式开启时逐块中继 |
| 防循环转发 | `X-Scatter-Forwarded` 请求头 | 携带该头的请求（来自对端节点转发）本地直接处理，不再二次选路 |
| 转发失败兜底 | `ScatterForwardEngine.Outcome` 非 `DELIVERED` | 全部候选失败/熔断且响应未提交 → 本地放行 `chain.doFilter` |
| 组网端口推导 | `ScatterConfiguration#scatterNodeSpec` | `plugin.scatter.port` 未配置时取 **`server.port + 12345`**（越界才回退空闲端口并告警）；自动发现要求各节点一致 |
| 只读管理端点 | `ScatterManagementController` | `management.enabled=true` 时 `/scatter/status` `/members` `/pool` `/events` `/faults` `/health` `/cluster` `/events/stream` |
| 写操作端点 | `ScatterAdminController` | 再加 `management.write-enabled=true` 时排空/策略/权重/同步/指标重置（`@Permission("ADMIN")`） |
| 转发统计 | `ScatterMetrics` | 本地/转发/失败/重试/流式/断流/跳过分类、按对端统计、60 分钟时序、p95/平均时延（`/scatter/status` 的 forward 段） |
| 成员事件 | `ScatterMemberEventBridge` → `ScatterMemberEvent` | `management.enabled=true` 时订阅 utils 成员变更、写事件历史并发布 Spring 事件，SSE 实时推送 |
| 跨节点聚合 | `ScatterManagementController#cluster` | `plugin.scatter.cluster.enabled=true` 时逐台拉对端 `status`+`health` 汇总；本节点直读本地快照 |

## 4. Bean 能力矩阵

`ScatterConfiguration` 本身是自动配置 Bean（`AutoConfiguration.imports` 登记，无 `@AutoConfiguration` 注解，与 discovery-starter 同款写法），`@EnableConfigurationProperties(ScatterProperties.class)` 完成配置绑定；`plugin.scatter.enabled=false` 时以下 Bean 全部不注册。

| Bean 名 | 类型 | 装配条件 | 可否覆盖 | 典型用途 |
|---|---|---|---|---|
| `scatterNodeSpec` | `ScatterNodeSpec`（record：nodeId / host / announceHost / port / servicePath / group / contextPath / serverPort / businessServerId） | `plugin.scatter.enabled=true` | 可以（普通 `@Bean` 覆盖规则） | 需要复用同一套节点口径时注入 |
| `scatter` | `Scatter`（实际类型 `ManagedScatter`） | `plugin.scatter.enabled=true`；`destroyMethod=close` | 可以 | 业务注入：`discovery()` 查询/登记成员、`getPort()` 拿组网端口 |
| `scatterMetrics` | `ScatterMetrics` | `plugin.scatter.enabled=true` | 可以 | self-balance 转发统计（`/scatter/status` 的 forward 段） |
| `scatterRuntimeState` | `ScatterRuntimeState` | `plugin.scatter.enabled=true` | 可以 | 排空/策略覆盖/业务权重的运行期状态（管理端点与 Filter 共用，重启回配置值） |
| `selfBalanceFilter` | `FilterRegistrationBean<SelfBalanceFilter>` | `plugin.scatter.enabled=true` 且 `plugin.scatter.self-balance=true`（缺省 `true`，`matchIfMissing=true`） | 可以 | 自动注册到 `/*`，顺序 `plugin.scatter.filter-order` |
| `scatterMemberEventHistory` | `ScatterMemberEventHistory` | `management.enabled=true` 且 Servlet Web 宿主（`ScatterManagementConfiguration` 门控） | 可以 | 成员事件与 admin 操作共用时间线（`/scatter/events`、SSE 回放源） |
| `scatterManagementController` | `ScatterManagementController` | 同上 | 可以 | 只读管理端点：status / members / pool / events / faults / health / cluster / events/stream |
| `scatterAdminController` | `ScatterAdminController` | 再加 `management.write-enabled=true`（缺省 `false`，`havingValue=true` 严格门控） | 可以 | 写端点：state / drain / undrain / strategy / weight / sync / sync/state / sync/cancel / metrics/reset（`@Permission("ADMIN")`，操作人由宿主 `AuthService` 取不到时记 `anonymous`） |
| `scatterMemberEventBridge` | `ScatterMemberEventBridge` | 同管理面门控 | 可以 | utils 成员变更转 Spring 事件 `ScatterMemberEvent`、写历史并经管理控制器 SSE 广播 |

## 5. 完整配置（含逐项示例）

配置类 `ScatterProperties`，前缀 `plugin.scatter.`。以下字段全部来自源码（YAML 用 kebab-case）。

### 5.1 配置总表

| 配置路径 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `plugin.scatter.enabled` | `boolean` | `true` | 总开关；缺省装配（`matchIfMissing=true`），显式 `false` 时本 starter 零装配、零副作用 |
| `plugin.scatter.protocol` | `String` | `tcp` | 组网协议：`tcp` / `udp`。`tcp` 为帧协议（4 字节长度头 + ScatterFrame，短连接，单帧上限 16MB）；`udp` 为数据报承载（无连接、不保证送达），生产建议 `tcp` |
| `plugin.scatter.port` | `int` | 无 → `server.port + 12345` | 组网监听端口。缺省按业务端口推导（同应用各实例可自动组网）；推导越界（>65535）才回退空闲端口并告警，此时需显式配置 |
| `plugin.scatter.host` | `String` | 无 → `Project.applicationHost` → `127.0.0.1` | 组网绑定地址 |
| `plugin.scatter.announce-host` | `String` | 无 → `host` | 对外通告地址（多网卡/NAT 场景与绑定地址不同时配置） |
| `plugin.scatter.node-id` | `String` | 无 → `{spring.application.name}@{announceHost}:{port}` | 节点唯一标识；组网 self 条目 `serverId` 同值 |
| `plugin.scatter.service-path` | `String` | 无 → `/{spring.application.name}` | 服务分组（发现路径），自动补前导 `/` |
| `plugin.scatter.group` | `String` | `default` | 组网范围（scatterId）；同组节点互相同步成员与负载 |
| `plugin.scatter.context-path` | `String` | 无 → `server.servlet.context-path` | 业务上下文路径，登记进业务端点 metadata，便于对端拼转发地址 |
| `plugin.scatter.seeds` | `List<String>` | `[]` | 种子地址列表（`host:port`，指向**组网端口**）；seed 模式下用于首次入网；**`protocol=udp` 时不可用**（UDP 是广播发现，配置 seeds 会启动失败） |
| `plugin.scatter.subnet` | `String` | 无 → 本机同网段（如 `192.168.1.0/24`） | 子网过滤（CIDR），仅 tcp 自动发现使用；网段推断失败时告警并跳过扫描；**`protocol=udp` 时不可用**（UDP 不扫网段，配置会启动失败） |
| `plugin.scatter.dns-zone` | `String` | 无 | DNS 发现模式的 zone（如 `scatter.local`）；非空即启用，优先级高于 udp/tcp 自动发现 |
| `plugin.scatter.dns-server-address` | `String` | 无 → 系统解析链路 | 解析器定向查询的 DNS 服务器（`host` 或 `host:port`）；按名自建内嵌服务端时自动指向它 |
| `plugin.scatter.dns-resolver-name` | `String` | `jndi` | 解析器 SPI 名：`jndi`（零依赖）/ `dnsjava`（需引入 `utils-support-dns-starter`） |
| `plugin.scatter.dns-server-name` | `String` | 无 | 内嵌 DNS 服务端 SPI 名：`simple`（UDP）/ `dnsjava`（UDP+TCP+EDNS）；留空不创建 |
| `plugin.scatter.dns-publisher-name` | `String` | 无 | 云 DNS 记录管理器 SPI 名（如 `cloudflare`）；与 `dns-server-name` 二选一，内嵌优先 |
| `plugin.scatter.dns-server-port` | `int` | `53` | 按名创建内嵌服务端时的监听端口；`0` = 系统分配（测试），非特权环境用 `5353` 等 |
| `plugin.scatter.dns-ttl` | `int` | `30` | DNS 发现模式下自身记录的 TTL（秒） |
| `plugin.scatter.auto-discovery` | `boolean` | `true` | 自动发现（组播 / gossip）开关 |
| `plugin.scatter.auto-discovery-interval` | `long` | `0` | 自动发现周期（毫秒）；≤0 用 utils 层缺省值 |
| `plugin.scatter.heartbeat-interval` | `long` | `0` | 心跳周期（毫秒）；≤0 用 utils 层缺省值 |
| `plugin.scatter.fail-remove-count` | `int` | `0` | 心跳连续失败多少次后剔除节点；≤0 用 utils 层缺省值 |
| `plugin.scatter.timeout-millis` | `long` | `0` | 网络 / 同步超时（毫秒）；≤0 用 utils 层缺省值 |
| `plugin.scatter.persistence-enabled` | `boolean` | `false` | 是否持久化成员表；Spring 宿主重启即无状态，按宿主形态把 utils 原始缺省（`true`）改为 `false` |
| `plugin.scatter.persistence-file` | `String` | 无 | 成员表持久化文件路径；仅 `persistence-enabled=true` 时生效 |
| `plugin.scatter.self-balance` | `boolean` | `true` | self-balance Filter 开关；开启后本节点收到请求按策略选中其它实例则反向代理转发 |
| `plugin.scatter.balance-strategy` | `String` | `weight` | 负载均衡策略：`weight` / `random` / `round`；也可指向自定义 `LoadBalance` SPI 名 |
| `plugin.scatter.max-forward-body-bytes` | `long` | `10485760`（10MB） | 转发请求体大小上限（字节），超限放弃转发、本地放行；≤0 不限制 |
| `plugin.scatter.filter-order` | `int` | `0` | self-balance Filter 注册顺序（值越小越靠前） |
| `plugin.scatter.management.enabled` | `boolean` | `false` | 只读管理端点（status/members/pool/events/faults/health/cluster/events/stream）与成员事件桥开关；需 Servlet Web 宿主 |
| `plugin.scatter.management.write-enabled` | `boolean` | `false` | 写操作端点（排空/恢复、策略热切换、权重调整、手动同步、指标重置）开关；需先 `management.enabled=true` |
| `plugin.scatter.cluster.enabled` | `boolean` | `false` | 跨节点聚合端点 `GET /scatter/cluster` 开关；仍需 `management.enabled=true` 才装配管理控制器 |
| `plugin.scatter.cluster.timeout-millis` | `long` | `3000` | 聚合时单台对端拉取超时（毫秒）；≤0 用 `3000`，上限 `10000` |
| `plugin.scatter.auth-token` | `String` | 无 | 控制面 HMAC 鉴权令牌；同组节点必须一致，空 = 不启用 |
| `plugin.scatter.forward-streaming` | `boolean` | `true` | 流式转发开关；开启时响应头到达即交付并逐块中继（SSE 可转发），关闭时整段快照且 SSE 跳过 |
| `plugin.scatter.forward-timeout-millis` | `long` | `0` | 转发连接/读取超时（毫秒）；≤0 用 utils 缺省（30 秒） |
| `plugin.scatter.forward-retries` | `int` | `0` | 转发失败后重试其它实例的次数；0 = 不重试（失败直接本地兜底） |
| `plugin.scatter.forward-breaker-threshold` | `int` | `0` | 对端连续失败熔断阈值；≤0 关闭熔断 |
| `plugin.scatter.forward-breaker-cooldown-millis` | `long` | `30000` | 熔断冷却时长（毫秒） |
| `plugin.scatter.forward-exclude-prefixes` | `List<String>` | `[]` | 永不转发的路径前缀（命中即本地处理，记 `path-excluded`） |
| `plugin.scatter.metadata.<key>` | `String` | 无 | 业务端点附加元数据（如 `version: v2`），随服务表登记，供路由匹配 |
| `plugin.scatter.routing-metadata-key` | `String` | 无 | 元数据路由键；非空且请求带路由头时，只在 `metadata[键]==头值` 的实例中选择 |
| `plugin.scatter.routing-header` | `String` | `X-Scatter-Route` | 元数据路由请求头名 |
| `plugin.scatter.routing-fallback-normal` | `boolean` | `false` | 路由未命中时是否回退普通负载均衡（false = 本地处理并记 `route-miss`） |

### 5.2 逐项详解与示例

#### 开关与协议

**`plugin.scatter.enabled`**（boolean，缺省 `true`）——总开关。缺省（不配置）即装配：监听组网端口并登记业务端点。显式 `false` 时本 starter 零装配、零副作用：不监听组网端口、不注册 Filter、不建任何 Bean。

```yaml
plugin:
  scatter:
    enabled: true
```

**`plugin.scatter.protocol`**（String，缺省 `tcp`）——组网协议，二选一：

- `tcp`：帧协议承载（4 字节长度头 + ScatterFrame，短连接一请求一响应，单帧上限 16MB），可靠有序，**生产建议**；
- `udp`：数据报承载（无连接、不保证送达），自动发现走多播 + 广播宣告，适合局域网零配置组网。

```yaml
plugin:
  scatter:
    protocol: udp   # 或 tcp（默认）
```

#### 节点身份

**`plugin.scatter.node-id`**（String，缺省 `{spring.application.name}@{announceHost}:{port}`）——节点唯一标识；组网 self 条目 `serverId` 同值，业务端点 `serverId` 为 `nodeId+":http"`。集群内必须唯一，重名会互相覆盖成员表。

```yaml
plugin:
  scatter:
    node-id: demo-service@10.0.0.10:9700
```

**`plugin.scatter.service-path`**（String，缺省 `/{spring.application.name}`，自动补前导 `/`）——服务分组（发现路径）；同 path + 同 group 的节点构成同一服务池，self-balance 只从该池选转发目标。

```yaml
plugin:
  scatter:
    service-path: /demo-service
```

**`plugin.scatter.group`**（String，缺省 `default`）——组网范围（scatterId）；不同 group 即使网络互通也不合并成员表，可用于隔离多套集群。

```yaml
plugin:
  scatter:
    group: order-cluster
```

**`plugin.scatter.context-path`**（String，缺省取 `server.servlet.context-path`）——业务上下文路径，写入业务端点 metadata 供对端拼转发地址；两节点不一致会转发 404，此时用它显式统一。

```yaml
plugin:
  scatter:
    context-path: /api
```

#### 地址与端口

**`plugin.scatter.port`**（int，缺省 `server.port + 12345`）——组网监听端口（控制面，无 HTTP）。不配置时按业务端口推导，因此**同应用各实例默认即可自动组网**；推导值越界（>65535）才回退空闲端口并告警，此时必须显式配置（各实例端口不一致会互相发现不了）。`seeds` 指向的也是这个端口（不是 `server.port`）。

```yaml
plugin:
  scatter:
    port: 9700
```

**`plugin.scatter.host`**（String，缺省 `Project.applicationHost` → `127.0.0.1`）——组网绑定地址；多网卡 / 容器环境显式指定，绑全部网卡用 `0.0.0.0`。

```yaml
plugin:
  scatter:
    host: 10.0.0.10
```

**`plugin.scatter.announce-host`**（String，缺省同 `host`）——对外通告地址；NAT / 端口映射 / 容器 published 地址等「对端连不到绑定地址」的场景配置。写入成员表供对端回连组网端口与拼转发地址。

```yaml
plugin:
  scatter:
    host: 0.0.0.0
    announce-host: 10.0.0.10
```

#### 发现模式（seed / 自动发现）

**`plugin.scatter.seeds`**（List&lt;String&gt;，缺省 `[]`）——种子地址列表 `host:port`（指向**组网端口**）。**非空即进入 seed 引导模式**（优先于自动发现）：只与 seed 同步成员表、seed 扩散、最小 nodeId 选举，不扫网段，跨网段 / 跨机房首选。首个引导节点留空即可。

```yaml
# B 节点通过 A 的组网端口入网
plugin:
  scatter:
    seeds:
      - 10.0.0.10:9700
```

**`plugin.scatter.auto-discovery`**（boolean，缺省 `true`）——自动发现开关，与 `seeds` 二选一（seeds 优先）：

- `true` + `tcp`（默认）：网段 gossip 扫描——对 `subnet` 内所有地址的同一 `plugin.scatter.port` 做 gossip 同步试探，连不上的地址超时跳过；
- `true` + `udp`：向 `255.255.255.255` 与多播组 `239.255.0.1` 宣告成员表，不逐台探测；
- `false` 且无 seeds：独立节点，不发现对端。

```yaml
plugin:
  scatter:
    auto-discovery: false   # 固定用 seed 引导时关掉
```

**`plugin.scatter.subnet`**（String，缺省本机非回环 IPv4 所在网段，如 `192.168.1.0/24`；推断失败告警并跳过扫描）——仅 tcp 自动发现使用；网段很大时显式收窄，减少无效试探。udp 模式不使用本项。

```yaml
plugin:
  scatter:
    subnet: 192.168.50.0/24
```

#### DNS 服务发现

**`plugin.scatter.dns-zone`**（String，缺省无）——非空即启用 DNS 发现模式（优先于 udp/tcp 自动发现）。节点登记为 SRV（`_scatter-<group>._tcp.<zone>`）+ A + TXT，每轮按 SRV 解析同组节点。**scatter 核心只认发现提供者 SPI**（`ScatterDiscoveryProvider`）：`dns-zone` 非空时选 SPI `dns`（实现随 `utils-support-dns-starter` 引入），本 starter 把 7 项配置映射成 `discovery("dns")` + `options`；DNS 实现内部再按 SPI 名取三种提供商（解析器 / 内嵌服务端 / 云记录管理器）：

| 配置路径 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `plugin.scatter.dns-server-address` | `String` | 无 → 系统解析链路 | 解析器定向查询的 DNS 服务器（`host` 或 `host:port`）；按名自建内嵌服务端时自动指向它 |
| `plugin.scatter.dns-resolver-name` | `String` | `jndi` | 解析器实现：`jndi`（零依赖）/ `dnsjava`（EDNS(0)，需 `utils-support-dns-starter`） |
| `plugin.scatter.dns-server-name` | `String` | 无 | 内嵌 DNS 服务端实现：`simple`（UDP）/ `dnsjava`（UDP+TCP+EDNS）；留空不创建 |
| `plugin.scatter.dns-publisher-name` | `String` | 无 | 云 DNS 记录管理器实现名（如 `cloudflare`）；与内嵌二选一，内嵌优先 |
| `plugin.scatter.dns-server-port` | `int` | `53` | 内嵌服务端监听端口；`0` = 系统分配（测试），非特权环境用 `5353` |
| `plugin.scatter.dns-ttl` | `int` | `30` | 自身记录 TTL（秒） |

```yaml
plugin:
  scatter:
    dns-zone: scatter.local
    dns-resolver-name: dnsjava
    dns-server-name: dnsjava
    dns-server-port: 5353
```

`dnsjava` 实现需引入 `utils-support-dns-starter`；用 `simple` + `jndi` 时零第三方依赖（仅 UDP）。云 DNS 需宿主引入对应实现（如 `utils-support-cloudflare-starter`）。按名自建的内嵌服务端在应用关闭（`close()`）时停止。

#### 周期与容错

| 配置路径 | 类型 | ≤0 时 utils 缺省 | 说明 |
|---|---|---|---|
| `plugin.scatter.auto-discovery-interval` | `long` | `30000`ms | 自动发现周期；tcp gossip 入网前 3 轮全量探测，之后每 3 轮一次全量、其余轮次随机选 4 个节点交换成员表 |
| `plugin.scatter.heartbeat-interval` | `long` | `30000`ms | 心跳周期 |
| `plugin.scatter.fail-remove-count` | `int` | `3` | 心跳连续失败 N 次剔除节点；调小摘得快但易误剔 |
| `plugin.scatter.timeout-millis` | `long` | `2000`ms | 网络 / 同步超时；高延迟链路调大 |

```yaml
plugin:
  scatter:
    auto-discovery-interval: 15000
    heartbeat-interval: 10000
    fail-remove-count: 5
    timeout-millis: 5000
```

#### 成员表持久化

**`plugin.scatter.persistence-enabled`**（boolean，Spring 宿主缺省 `false`）——是否持久化成员表。utils 原始缺省 `true`，本 starter 按宿主形态改为无状态：重启后靠重新发现 / seed 重建。节点地址固定、想跳过重启后的发现等待时再开启。

**`plugin.scatter.persistence-file`**（String，缺省 `.scatter-nodes.json`，落在进程工作目录）——持久化文件路径，仅 `persistence-enabled=true` 时生效。

```yaml
plugin:
  scatter:
    persistence-enabled: true
    persistence-file: /var/lib/demo/scatter-nodes.json
```

#### self-balance 反向代理

**`plugin.scatter.self-balance`**（boolean，缺省 `true`）——self-balance Filter 开关；`false` 时只组网不转发（不注册 Filter）。

**`plugin.scatter.balance-strategy`**（String，缺省 `weight`）——`weight` / `random` / `round`，或自定义 `LoadBalance` SPI 名。本 starter 登记的业务端点固定 `weight=1.0`；`weight` 语义是「选中即权重减半」，长程分布近均匀。

**`plugin.scatter.max-forward-body-bytes`**（long，缺省 `10485760` 即 10MB）——转发请求体上限，超限放弃转发、本地放行；≤0 不限制。multipart 上传本就命中跳过条件、不走转发。

**`plugin.scatter.filter-order`**（int，缺省 `0`）——Filter 注册顺序，值越小越靠前；要抢在鉴权等 Filter 之前转发就调负值。

```yaml
plugin:
  scatter:
    self-balance: true
    balance-strategy: round
    max-forward-body-bytes: 20971520   # 20MB
    filter-order: -100
```

### 5.3 发现模式完整示例

**模式一：seed 引导（跨网段 / 跨机房首选）**——各节点端口一致，非引导节点配 `seeds`：

```yaml
# 引导节点 A（10.0.0.10）
plugin:
  scatter:
    enabled: true
    protocol: tcp
    port: 9700
    group: default
    auto-discovery: false        # 纯 seed 模式可关掉自动发现
```

```yaml
# 成员节点 B（10.0.0.11）
plugin:
  scatter:
    enabled: true
    protocol: tcp
    port: 9700
    group: default
    auto-discovery: false
    seeds: [ "10.0.0.10:9700" ]  # 指向 A 的组网端口，不是 server.port
```

**模式二：tcp 网段自动发现（默认，局域网零配置）**——不配 seeds；各节点业务端口相同时组网端口自动推导一致（`server.port + 12345`），也可显式固定 `port`：

```yaml
plugin:
  scatter:
    enabled: true
    protocol: tcp              # 默认即是
    port: 9700                 # 不配则取 server.port + 12345
    subnet: 192.168.50.0/24    # 不配则默认本机同网段
```

**模式三：udp 广播 / 多播自动发现（局域网零配置，免扫网段）**：

```yaml
plugin:
  scatter:
    enabled: true
    protocol: udp
    port: 9700                 # 各节点一致；udp 模式忽略 subnet
    # 多播组固定 239.255.0.1（utils 缺省，本 starter 未暴露修改项）
```

**模式四：DNS 服务发现（跨网段 / 跨机房，走共享 DNS 或内嵌服务端）**——`dns-zone` 非空即启用，优先级高于 udp/tcp 自动发现：

```yaml
plugin:
  scatter:
    enabled: true
    port: 9700
    dns-zone: scatter.local
    dns-resolver-name: dnsjava        # 或 jndi
    dns-server-name: dnsjava          # 内嵌服务端；已有共享 DNS 时留空并配 dns-server-address
    dns-server-port: 5353             # 53 需管理员权限
    # dns-publisher-name: cloudflare  # 或改用云 DNS 记录管理器（与 dns-server-name 二选一）
```

节点登记为 SRV（`_scatter-<group>._tcp.<zone>`）+ A + TXT（`serverId=` 与元数据），每轮按 SRV 解析同组节点。**scatter 核心经 `ScatterDiscoveryProvider` SPI 选中 `dns` 实现（不依赖 DNS 类型）**；DNS 实现内部再按 SPI 名取三种提供商（`DnsResolverProvider` / `DnsServerProvider` / `DnsProvider`）。本 starter 只做配置映射：`dns-zone` 非空 → `discovery("dns")` + `options`（`dns.zone` / `dns.resolver` / `dns.server` / `dns.publisher` / `dns.server-port` / `dns.server-address` / `dns.ttl`）；按名自建的内嵌服务端在 `close()` 时停止，解析器自动指向它。`dnsjava` 实现位于 `utils-support-dns-starter`（UDP+TCP+EDNS），`simple`/`jndi` 在 utils common（零依赖）。

> 各模式下，业务端点（`server.port`）都会登记进服务池；self-balance 转发永远走 HTTP 业务端口，不会打到组网端口。

### 5.4 生产配置建议

- `plugin.scatter.port` **建议显式固定**且全网一致（自动发现按同一端口试探/宣告）；不配时按 `server.port + 12345` 推导，同业务端口的多实例天然一致，业务端口不同的实例必须显式统一；
- 跨网段 / 云环境用 **seed 模式**，不要依赖网段扫描与广播；
- 多网卡 / NAT 给 `plugin.scatter.announce-host` 配对端真实可达的地址；
- 心跳与发现周期默认 30s；进程被杀后最迟约 `heartbeat-interval × fail-remove-count`（默认 90s）被摘除，要求更快摘除就调小两者；
- `persistence-enabled` 保持 `false`（Spring 宿主无状态重启），除非明确要跳过重启后的发现等待。

### 5.5 管理面（只读，缺省关闭）

`plugin.scatter.management.enabled=true`（且宿主为 Servlet Web 应用）时新增只读端点与成员事件桥（均在 `ScatterManagementController`，类级路径 `/scatter`）：

| 端点 | 返回 |
|---|---|
| `GET /scatter/status` | 节点口径（nodeId / 组网端口 / 业务端口 / group / 策略）+ 观测快照（成员数拆控制面/业务端点、发现轮次、同步/心跳/帧计数、模式）+ 转发统计（local/forwarded/failed/retried/streamed/streamBroken/skipped 分类、按对端统计、60 分钟时序、p95/平均时延、熔断快照）+ 生效配置（`config` 段，令牌只回是否启用不回原文）+ 运行期状态（排空/策略覆盖/当前权重） |
| `GET /scatter/members` | 成员快照（serverId / host / port / protocol / weight / seed / self / 心跳失败数 / lastSeen）；无参返回全量数组，带 `keyword/protocol/page/pageSize/sort/order` 时服务端过滤排序分页返回 `{total,page,pageSize,items}`（`sort=serverId|weight|heartbeatFailures|lastSeenAtMillis`，缺省数值降序、`serverId` 升序） |
| `GET /scatter/pool` | 本服务分组下登记的全部实例（tcp/udp 控制面条目与 http 业务条目并存，含 `uriSpec` 与元数据）；带 `keyword/protocol/page/pageSize` 时服务端过滤分页 |
| `GET /scatter/events?limit=60` | 成员变更事件历史（最新在前，上限 200）：`occurredAtMillis/serviceName/event/serverId/host/port/protocol/weight/metadata` |
| `GET /scatter/events/stream` | SSE 实时推送（`text/event-stream`）：连上先推 `ready` 帧与最近 60 条历史快照，后续新事件以 `events` 帧实时下发，断连自动摘除 |
| `GET /scatter/faults` | 故障诊断：鉴权失败帧数、被拒成员数、发现轮/同步/心跳失败数、冷却中对端（含失败率）与失败率最高 Top5 对端、`healthy` 布尔 |
| `GET /scatter/health` | 健康探针：`health=UP/DOWN`（调度无轮次即 DOWN）+ `reason/discoveryRounds/lastRoundAtMillis/roundAgeMillis/memberCount/syncFailures` + 结构化 `checks[]`（scheduler/lastRound/members 三项各自结论，老字段不变） |
| `GET /scatter/cluster` | 跨节点聚合（需再开 `cluster.enabled`，见下）：逐台拉对端 `status`+`health` 汇总，本节点直读本地快照不发 HTTP |

- 响应统一为 `ReturnResult`；读取异常时端点降级为空数据，不抛 500。
- 成员变更同时以 Spring 事件 `ScatterMemberEvent` 发布（ADD / UPDATE / REMOVE 等成员事件，admin 操作记 `admin` 命名空间），宿主可订阅做推送或审计；事件桥同时写历史并经 SSE 广播。
- 数据是本宿主 JVM 视角；跨节点聚合需再开 `plugin.scatter.cluster.enabled=true`（见 §5.6），不开启时 `/scatter/cluster` 返回 `enabled=false` 空视图（HTTP 200），不伪造数据。
- 缺省 `false`：不注册端点、不订阅事件，对宿主零影响。

`plugin.scatter.management.write-enabled=true` 时额外提供写端点（类级 `@Permission(role={"ADMIN"})`，只作用于本进程实例，重启后回到配置值；操作人由宿主 `AuthService` 取不到时记 `anonymous` 并审计入事件历史）：

| 端点 | 作用 |
|---|---|
| `GET /scatter/admin/state` | 当前运行期状态（drained / 策略覆盖 / 生效策略 / 当前权重 / 排空前权重） |
| `POST /scatter/admin/drain` | 排空：暂停本节点对外转发，业务权重降为 0 |
| `POST /scatter/admin/undrain` | 解除排空：恢复转发并恢复进入排空前的权重 |
| `PUT /scatter/admin/strategy?value=weight|random|round` | 运行期切换负载均衡策略（可为自定义 SPI 名）；空值恢复配置值 |
| `PUT /scatter/admin/weight?value=0.5` | 运行期调整业务权重（0~100，超出按边界截断） |
| `POST /scatter/admin/sync` | 手动触发一轮发现（任务化受理，后台执行，55s 整体超时收口） |
| `GET /scatter/admin/sync/state` | 当前同步任务状态（taskId/state/startedAt/finishedAt/discoveryRounds/error） |
| `POST /scatter/admin/sync/cancel` | 取消运行中同步（标记失败；调度线程不可中断时等其自然收口） |
| `POST /scatter/admin/metrics/reset` | 重置转发统计、按对端统计、时序桶与熔断状态（重置点回到当前时刻） |

### 5.6 控制面鉴权、流式转发与跨节点聚合

- `plugin.scatter.auth-token`：非空即启用组网帧 HMAC 鉴权（utils `ScatterFrameAuth` 实现）；同 group 全部节点必须一致，令牌不一致的帧被丢弃并计入 `authFailFrames`（`/scatter/status` 可见）。
- `plugin.scatter.forward-streaming`（缺省 `true`）：开启后转发走流式——响应头到达即回写下游并逐块中继（`streamed` 同步计入 `forwarded`），适用于 SSE / NDJSON 与大响应体；发送失败（响应头未交付）可回退下一候选，响应头已交付后断流只关流收口并计 `streamBroken`，不再重试其它实例，避免重复交付。关闭后一切走整段快照（原行为），且 SSE 请求恢复命中跳过条件。
- `plugin.scatter.forward-retries`：首个目标失败后按服务池顺序重试其它 http 实例；`0` 保持原语义（失败直接本地兜底）。
- `plugin.scatter.forward-timeout-millis`：转发连接/读取超时；`≤0` 用 utils 缺省 30 秒。
- `plugin.scatter.forward-breaker-threshold` / `forward-breaker-cooldown-millis`：对端连续失败达到阈值后临时移出候选，冷却后放行一次探测；失败计数按 serverId 隔离。`/scatter/faults` 与 `/scatter/status` 的 `forward.breakers` 可见当前冷却对端。
- 统计口径：`/scatter/status` 的 forward 段含 `local / forwarded / failed / retried / streamed / streamBroken / skipped`、跳过原因分类（含熔断 `circuit-open`、排空 `drained`、路径排除 `path-excluded`、路由未命中 `route-miss`）、按对端统计、最近 60 分钟分桶时序与 p95/平均时延。

**跨节点聚合（`GET /scatter/cluster`）**：需 `management.enabled=true` 且 `cluster.enabled=true`（缺省关闭，关闭时端点仍可达但返回 `enabled=false` 空视图）：

- 按本节点服务池的 http 业务端点逐台拼 `http://host:port/context-path/scatter/status` 与 `/scatter/health` 拉取；本节点按 `businessServerId` 直读本地 `status`/`health` 快照，不发 HTTP；
- 连接失败、非 200 或报文缺 `data` 段时该行标 `reach=unreachable` 并保留 `error` 原因，不伪造转发数字；`health` 拉取失败不影响 `status` 已到（保留 `reach=remote`，健康未知）；
- 全局 `totals` 只累加可达节点的 `forwarded/failed/local/skipped/retried/streamed/streamBroken/memberCount/nodeCount/endpointCount` 等计数（缺失按 0），另给 `unreachableCount` 与 `generatedAtMillis`；
- 单台超时由 `cluster.timeout-millis` 控制（缺省 `3000`，≤0 回落 `3000`，上限 `10000`）。

**运行期控制语义（写端点）**：

- **排空**只影响本进程：本节点收到请求后一律本地处理、不再对外转发，同时把业务端点权重降到 0；
  使用 `weight` 策略的对端会降低选中本节点的概率，`random` / `round` 策略仍可能转发过来。
  需要彻底停止接收流量时应配合停机或 LEAVE。
- **策略热切换**与**权重调整**只变更本进程内存状态与本地服务表条目，不改配置文件；重启即恢复。
  权重变更经成员同步传播到对端存在一轮发现/同步延迟。
- 写端点缺省关闭（`plugin.scatter.management.write-enabled=false`），开启前先评估生产影响。

### 5.7 元数据路由与路径排除

- `plugin.scatter.metadata.<key>: <value>`：随业务端点写入服务表（如 `version: v2`、`zone: bj`），供路由匹配与对端展示。
- `plugin.scatter.routing-metadata-key`：启用元数据路由（如 `version`）；请求携带 `plugin.scatter.routing-header`（缺省 `X-Scatter-Route`）时，只在 `metadata[键]==请求头值` 的业务实例中转发，按权重降序尝试。
- `plugin.scatter.routing-fallback-normal`：路由未命中时 `false`（缺省）= 本地处理并记 `route-miss`；`true` = 回退普通负载均衡。
- `plugin.scatter.forward-exclude-prefixes`：永不转发的路径前缀（命中即本地处理，记 `path-excluded`），如 `/actuator`、`/admin`。
- **跳过口径**：带防循环头、WebSocket 升级、已开始异步、multipart 上传、请求体超过 `max-forward-body-bytes` 仍按跳过条件本地处理（命中原因见 `skipReason` 与统计分类）；SSE 只有在 `forward-streaming=false` 时才跳过，开启时走流式中继（见 §5.6）。

## 6. 使用方式

### 6.1 Maven 坐标

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-scatter-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

### 6.2 依赖说明

| 依赖 | 作用 | 是否必需 |
|---|---|---|
| `spring-support-common-starter` | `Project`（地址/端口探测）、OAuth 契约（写端点 `ADMIN` 与操作人审计），并传递 `utils-support-common-starter`（`Scatter` / `ScatterBuilder` / `ScatterServiceDiscovery` / `HttpClientFactory`） | 必需（pom 唯一编译依赖；`jakarta.servlet-api` 由父 POM 以 `provided` 继承提供） |
| `junit-jupiter` | 门户测试（`ScatterConfigurationPortalTest`，仅 JUnit 5、不引 mockito） | 仅测试（`scope=test`） |

本模块 pom **不引入任何 HTTP 客户端或组网实现**：转发腿与组网全部复用 `utils-support-common-starter` 里已有的能力，无新增三方依赖。

### 6.3 最小启用示例（单节点零配置）

基本就是自动集群：宿主不需要写任何 `plugin.scatter.*` 配置，引依赖即组网（`enabled` 缺省 `true`、组网端口缺省 `server.port + 12345`、业务端点自动登记）。下面这份显式配置与零配置等价，只是把缺省值写出来便于对照；真正最小只需宿主自身的 `spring.application.name` 与 `server.port`：

```yaml
spring:
  application:
    name: demo-service
server:
  port: 8080
# 以下全可省（缺省：enabled=true / protocol=tcp / port=server.port+12345 / group=default / self-balance=true / balance-strategy=weight）
# plugin:
#   scatter:
#     enabled: true
#     protocol: tcp
#     group: default
#     self-balance: true
#     balance-strategy: weight
```

启动即完成组网并登记业务端点（日志 `[Scatter] 组网已启动` / `[Scatter] 业务端点已注册`）。单节点时服务池内只有自己（控制面条目 + 业务条目），所有请求本地放行，Filter 等价于直通。

### 6.4 多节点组网 + self-balance

同 `group`、同 `service-path` 的节点互为服务池。B 节点通过 `seeds` 指向 A 的**组网端口**入网：

```yaml
# 节点 A（10.0.0.10）——引导节点，seeds 可留空
plugin:
  scatter:
    enabled: true
    port: 9700
    group: default
```

```yaml
# 节点 B（10.0.0.11）——通过种子入网
plugin:
  scatter:
    enabled: true
    port: 9700
    group: default
    seeds:
      - 10.0.0.10:9700     # 指向 A 的组网端口，不是 server.port
```

两节点都起 self-balance 后：任一节点收到请求，按 `balance-strategy` 从服务池选实例；选中对方就把请求（含上下文路径与查询串）转发到对方 `server.port` 的业务端点，响应原样回写；选中自己则本地处理。某节点优雅下线时先广播 LEAVE，对端立即把它剔出服务池。

### 6.5 直接使用 Scatter API

```java
@Service
@RequiredArgsConstructor
public class ClusterInfoService {

    private final Scatter scatter;

    /** 当前服务池内全部条目（控制面 tcp/udp 条目与业务 http 条目并存，不只业务实例） */
    public Collection<Discovery> peers() {
        return scatter.discovery().getServiceAll("/demo-service");
    }

    /** 组网监听端口 */
    public int meshPort() {
        return scatter.getPort();
    }
}
```

需要只看业务实例时自行按 `protocol=http` 过滤，或注入 `ScatterNodeSpec` 取 `${servicePath}`。`ScatterServiceDiscovery` 同时实现了 utils 层 `ServiceDiscovery` 契约：`registerService` / `unregisterService` / `updateService` / `getService` / `getServiceAll` / `subscribe` 均可用；宿主如需把额外端点（如其它协议端口）登记进同一服务池，直接调 `registerService` 即可。框架已在启动时自动登记本节点业务端点，宿主不应再重复登记自身业务条目。

## 7. 使用场景

**适用**：

- 无中心注册中心的**去中心化对等组网**：几个对等节点自动互发现、同步成员表、选举引导节点，不部署 Nacos/ZK/Redis；
- 同一服务的多实例之间做 **self-balance 负载均衡 / 反向代理**：每个节点既是服务端又是转发器，请求落到谁身上都行；
- 需要在业务代码里直接拿集群成员视图（注入 `Scatter`，读 `getServiceAll`）做自定义协同。

**不适用/慎用**：

- 需要强一致注册中心、命名空间分级、灰度元数据中心化管理——用 `spring-support-discovery-starter` 接 nacos / zookeeper / redis / apollo，本模块是「无注册中心」的对等模型；
- **大文件上传（multipart）、WebSocket 升级、已开始的异步请求**——self-balance Filter 对这些请求一律本地放行（见跳过条件），不会转发；SSE 在 `forward-streaming=true`（缺省）时可流式转发，关闭流式后才本地放行；需要转发其它长连接流量请放专门的网关；
- **WebFlux 宿主**——self-balance Filter 是 jakarta Servlet Filter，只在 Servlet Web 宿主生效；
- 跨网段 / 防火墙环境——组网端口（`plugin.scatter.port`）与业务端口（`server.port`）都必须双向可达，`udp` 模式还需放行组播/数据报。

**与相邻模块的取舍**：discovery-starter 面向「注册中心」模型（client/server/embbed + 外部注册中心协议），注册中心挂了可降级为本地空实现；scatter-starter 面向「去中心化对等组网」模型（无注册中心，成员表 gossip 同步 + ELEC 选举），并把 self-balance 反向代理内置成开箱即用的 Filter。两者同源于 utils 层 `ServiceDiscovery` 契约（`ScatterServiceDiscovery` 也是其实现），可并存。

## 8. 扩展点

**`LoadBalance` SPI（自定义负载均衡）**：实现 `com.chua.common.support.lang.balance.LoadBalance` 并以 `@Spi("自定义策略名")` 登记，`plugin.scatter.balance-strategy=自定义策略名` 即可生效。内置策略：`weight`（`WeightLoadBalance`）、`random`（`RandomRoundLoadBalance`）、`round`（`RoundLoadBalance`）。

**`ScatterServiceDiscovery`（成员表操作）**：宿主可继续调用 `registerService` / `unregisterService` / `updateService` 维护自定义端点，或 `subscribe(servicePath, listener)` 订阅成员变更（需确认所选传输实现 `isSupportSubscribe()` 为 `true`）。

**`ScatterBuilder`（非 Spring 场景）**：utils 层同一套 API 可脱离 Spring 直接使用（`ScatterBuilder.tcp().build()` 零配置启动，内部自注册控制面条目；双节点经种子入网时再显式写 `nodeId/port/servicePath/seeds`），本模块只是它的 Spring 装配壳，并在此之上自动登记业务 HTTP 端点。

**self-balance 跳过与排除**：`SelfBalanceFilter#skipReason` 是 `private`，不提供 `shouldForward` 扩展点。需要新增排除时优先用配置项 `forward-exclude-prefixes`；确需代码级扩展时自行子类化并覆盖 `doFilter`，或在宿主再叠一个更高优先级的 Filter 短路。元数据路由见 `ScatterRoutingOptions`（键为空禁用）。

## 9. 常见问题

**Q1：引入依赖后没有任何组网日志？**
`plugin.scatter.enabled` 缺省 `true`，正常应直接装配；确认没有把它显式关成 `false`（含宿主 yml / 命令行参数），再确认启动日志出现 `[Scatter] 组网已启动` 与 `[Scatter] 业务端点已注册` 两行。

**Q2：请求没有被转发，全部本地处理？**
按顺序排查：① 服务池内只有本节点（`getServiceAll(servicePath)` 看条目数，单实例时转发无从谈起）；② 负载均衡恰好选中自己（`weight` 策略下正常现象）；③ 命中跳过条件——带 `X-Scatter-Forwarded` 头、WebSocket 升级、异步已开始、multipart 上传、请求体超过 `plugin.scatter.max-forward-body-bytes`、命中路径排除前缀、路由未命中（`route-miss`）或本节点已排空（`drained`）；④ SSE 在 `forward-streaming=false` 时命中跳过（缺省开启则流式转发，不在此列）；⑤ `plugin.scatter.self-balance` 被关成 `false`。

**Q3：转发过去的请求报 404 / 路径不对？**
转发路径 = 上游请求的 `requestURI + queryString` 原样透传，且对端 metadata 里带 `context-path`。确认两节点 `server.servlet.context-path` 口径一致；不一致时用 `plugin.scatter.context-path` 显式指定登记值。

**Q4：节点之间互相发现不了？**
依次检查：`plugin.scatter.group` 是否一致（同组才互相同步）、`plugin.scatter.service-path` 是否一致、各节点 `plugin.scatter.port` 是否一致（不配置时按 `server.port + 12345` 推导，业务端口不同的实例会推导出不同组网端口，需显式统一；自动发现按**同一端口**试探/宣告）、`seeds` 是否指向对方**组网端口**（不是 `server.port`）、组网端口防火墙是否放行、`plugin.scatter.subnet` 是否把对端网段过滤掉了。`udp` 模式还需确认组播/数据报可达。

**Q5：组网端口和业务端口是什么关系？**
两个平面、两组条目：组网 self 条目（`serverId=nodeId`，protocol=`tcp`/`udp`，port=`plugin.scatter.port`）负责成员表同步/选举/心跳；业务端点条目（`serverId=nodeId+":http"`，protocol=`http`，port=`server.port`）供 self-balance 转发与业务发现使用。两组 serverId 不同，`updateService` 不会互相覆盖；self-balance 只按 `protocol=http` 选实例，绝不会把业务请求打到对端组网端口。

**Q6：节点下线后，其它节点多快感知？**
优雅关闭（容器 `close()`）时先广播 `LEAVE`，对端**立即**剔除本节点，不存在转发到已停实例的窗口；异常掉线（进程被杀、断网）靠心跳连续失败计数（`plugin.scatter.fail-remove-count`）剔除，期间转发可能命中死节点——此时转发异常且响应未提交，Filter 会本地放行兜底。

**Q7：和 discovery-starter 怎么选？**
有注册中心诉求（集中管理、强一致、跨机房元数据）→ discovery-starter；纯对等组网 + 实例间互为备份转发、不想引入任何中心组件 → 本模块。二者底层同源，可共存，但同一个服务池不要混用两套注册口径。

## 能力矩阵

| 功能 | 状态 | 依据 |
|---|---|---|
| 配置开关（共 4 处 ConditionalOnProperty，外加管理面双条件） | 支持 | `enabled`（缺省 true）、`self-balance`（缺省 true）、`management.enabled`（缺省 true + Servlet Web 双条件）、`management.write-enabled`（缺省 false 且需先开 enabled）；见下开关表 |
| HTTP 端点 | 支持 | 只读 `/scatter/status|members|pool|events|faults|health|cluster|events/stream`；写端点 `/scatter/admin/state|sync|sync/state|sync/cancel|drain|undrain|strategy|weight|metrics/reset`（`ScatterManagementController` / `ScatterAdminController` 源码映射） |
| 流式转发 | 支持 | `plugin.scatter.forward-streaming`（缺省 true）：响应头交付即逐块中继，断流计 `streamBroken` 不重试；关闭走整段快照（`ScatterForwardEngine#attemptStreaming`） |
| 跨节点聚合 | 支持 | `plugin.scatter.cluster.enabled`（缺省 false）：本节点直读、逐台拉对端 `status`+`health`、失败标 `unreachable` 只累加可达节点（`ScatterManagementController#cluster`） |
| 门户测试 | 支持 | `ScatterConfigurationPortalTest` 10 例：缺省开启与端口推导、`enabled=false` 零装配、越界回退、Binder 前缀、聚合配置绑定、管理面门控、同步任务生命周期、指标时序与历史契约 |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 `@Spi` 注解（见 §3）；自定义 `LoadBalance` 经 `balance-strategy` 按名取用 utils SPI，不由本模块提供索引 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 装配条件 | 不配置时 |
|---|---|---|
| `plugin.scatter.enabled` | `ScatterConfiguration` 类级 `@ConditionalOnProperty(..., havingValue="true", matchIfMissing=true)` | 开启（不写配置即组网） |
| `plugin.scatter.self-balance` | `selfBalanceFilter` Bean 级同款门控 | 开启（不写配置即注册 Filter） |
| `plugin.scatter.management.enabled` | `ScatterManagementConfiguration` 类级：`havingValue="true"` + `matchIfMissing=true`（缺省开启）+ Servlet Web 双条件 | 开启（只读管理端点与事件桥；显式 `false` 才关闭） |
| `plugin.scatter.management.write-enabled` | `scatterAdminController` Bean 级：`havingValue="true"`（且外层管理面已装配） | 关闭（无写端点） |
| `plugin.scatter.cluster.enabled` | 非装配条件，是端点内二次判断：`/scatter/cluster` 仅在 `management.enabled=true` 时存在，`cluster.enabled=false` 时返回 `enabled=false` 空视图 | 关闭（聚合为空视图，不伪造数据） |

