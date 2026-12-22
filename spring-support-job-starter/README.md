# spring-support-job-starter

自研分布式任务调度 starter：`@Job` 注解 + Spring `@Scheduled` 双扫描入口，按 `SCHEDULER` / `EXECUTOR` / `SINGLE` 三种角色装配；默认 `SINGLE` 单机开箱即用，集群模式经 utils 层 `SyncClient` / `SyncServer` 长链同步拆分调度中心与执行器。在 spring-support 体系中承担「分布式任务」能力域，是宿主应用引入即用的任务调度组件（启动时向 `ServiceInfoRegistry` 注册 `job` 标志）。

- 自动配置入口：`JobRedisAutoConfiguration` / `JobMybatisAutoConfiguration` / `JobAutoConfiguration`（注册于 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`，无 `spring.factories`）
- 配置前缀：`plugin.job`（`JobProperties.PRE`），`enable` 缺省即启用
- 持久化与选主：MyBatis 台账、日志、扫描缓存和数据库选主已并入本模块；MyBatis/Redis 运行时依赖均为 `provided`，默认使用 MyBatis，Redis 仅在宿主提供 Redis 运行时并显式设置 `cluster.resolver=redis` 时启用
- 基线：`4.0.0.51`，父级 `spring-support-parent-starter 4.0.0.51`，Spring Boot `4.1.2`

## 1. 架构图

```mermaid
flowchart TB
    HOST["宿主业务应用（Spring Boot 4.1.2）"]
    subgraph JOB["spring-support-job-starter"]
        API["接入层：@Job / @Scheduled 声明<br/>JobAnnotationScanner / ScheduledAnnotationScanner"]
        GOV["治理层：JobOperator / JobGovernanceService / JobManageController"]
        LOOP["调度层：JobLeaderLoop / LeaderElector / LeaderElectionResolver / JobRepository"]
        SYNC["传输层：JobSyncBus / SchedulerSyncBinder / ExecutorSyncBinder / GlueSyncService"]
        EXE["执行层：JobExecutor / JobHandlerFactory / ScriptGlueHandlers"]
        LOG["观测层：JobLogSink / JobLogRepository / AsyncLogWriter"]
        API --> GOV --> LOOP --> SYNC --> EXE --> LOG
    end
    NET["utils 层（compile 强依赖）<br/>utils-support-network-starter：SyncClient / SyncServer SPI<br/>utils-support-rsocket-starter：tcp/websocket/udp/http/rsocket 实现"]
    CS["spring-support-common-starter：ServiceInfoRegistry / 日志"]
    PERSIST["MyBatis 持久化（provided）<br/>sys_job / sys_job_log / sys_job_cluster"]
    RE["Redis 选主（provided，显式启用）"]
    WM["宿主 WebMVC：/v2/job/** 治理接口"]
    HOST --> JOB
    SYNC --> NET
    JOB --> CS
    JOB --> PERSIST
    JOB --> RE
    JOB -.->|Servlet Web + manage.enable!=false（缺省开）| WM
```

依赖方向：宿主 → 调度核心 → common 层 / utils 层。MyBatis 与 Redis 实现已并入本模块，但运行时依赖为 `provided`：宿主持有 MyBatis 时默认启用数据库台账/日志/选主，缺少时回退内存实现；Redis 仅在宿主提供运行时并显式配置 `cluster.resolver=redis` 时启用。Servlet Web 与治理开关共同控制 HTTP 出口。

## 2. 核心流程图

以默认 `SINGLE` 角色的「扫描 → 派发 → 执行 → 日志」数据流为例；集群模式下 `JobSyncBus` 的本地投递换成 `SchedulerSyncBinder` → `SyncServer` 长链粘性单播下发，执行日志再反向回传调度端落库。

```mermaid
sequenceDiagram
    autonumber
    participant Scan as JobAnnotationScanner
    participant Repo as JobRepository（内存/MyBatis）
    participant Loop as JobLeaderLoop
    participant Bus as JobSyncBus
    participant Exe as JobExecutor
    participant Sink as JobLogSink
    Note over Scan: 启动期 afterSingletonsInstantiated()
    Scan->>Repo: upsert(JobDefinition)
    Note over Loop: @PostConstruct 启动守护线程
    loop 每 scan-interval-ms（默认 1000ms）
        Loop->>Loop: leaderElector.isLeader() 校验
        Loop->>Repo: findDue(now, preReadMs, 200, group)
        Repo-->>Loop: 到期任务列表
        Loop->>Bus: publish("job-cmd", 派发负载)
        Bus->>Exe: 订阅 job-cmd 触发
        Exe->>Exe: JobHandlerFactory 取处理器并提交执行池
        Exe->>Bus: publish("job-log", JobLogEvent)
        Bus-->>Sink: LocalJobLogBinder 转写 JobLogEvent
    end
```

## 3. 能力清单

| 能力域 | 关键类 | 入口/触发方式 |
|---|---|---|
| 任务声明 | `annotation.Job`、`JobAnnotationScanner`、`JobHandlerFactory` | 无参方法上标注 `@Job("xxx")` |
| Spring 原生调度 | `ScheduledAnnotationScanner`、`TaskScheduler` | `@Scheduled(cron = "${...}")`，占位符由 `Environment` 解析 |
| 三模式装配 | `JobAutoConfiguration`、`JobProperties.Role` | `plugin.job.role = SCHEDULER / EXECUTOR / SINGLE`（缺省 `SINGLE`） |
| 扫表与派发 | `JobLeaderLoop`、`InMemoryJobRepository`、`MybatisJobRepository` | 每秒扫描（`cluster.scan-interval-ms`），预读窗 `cluster.pre-read-ms` |
| Leader 选举 | `LeaderElector`、`LeaderElectionResolver`、`ClusterElectionHeartbeat` | `cluster.resolver` / `cluster.election-namespace` / `cluster.lease-seconds` |
| 长链同步 | `JobSyncBus`、`SchedulerSyncBinder`、`ExecutorSyncBinder`、`GlueSyncService` | `sync.scheduler.*` / `sync.executor.*` |
| 任务执行 | `JobExecutor`、`JobSpec`、`JobHandler` | `pool.virtual=true` 虚拟线程，否则平台线程池 |
| 执行日志 | `JobLogSink`、`StdoutJobLogSink`、`MybatisJobLogSink`、`AsyncLogWriter`、`LocalJobLogBinder` | `log.*` 配置 |
| 脚本任务（Glue） | `GlueSyncService`、`GlueSynthesizer`、`ScriptGlueHandlers` | 台账 `glueType` / `glueSource`，正文按版本号同步 |
| 任务治理 | `JobOperator`、`DefaultJobOperator`、`JobGovernanceService`、`JobManageController` | 进程内注入 `JobOperator`（declare / updateSchedule / trigger / changeStatus / remove）；HTTP 出口需 Servlet Web + `manage.enable` 未显式关闭（缺省开） + `/v2/job/**` |
| 失败告警 | `JobAlarmNotifier`、`CompositeJobAlarmNotifier` | 宿主注册通道 Bean，按台账 `alarmType` 路由 |
| 扫描缓存 | `JobScanCache`、`ScanCache`、`NoopScanCache` | `cache.enabled` / `cache.ttl-ms` |

## 4. Bean 能力矩阵

默认 Bean 带 `@ConditionalOnMissingBean`，宿主声明同类型 Bean 即可覆盖。MyBatis 与 Redis 实现均已并入核心：宿主具备 MyBatis 运行时时默认装配数据库仓库、日志和选主；Redis 仅在显式选择 `redis` 且具备 Redis 运行时时优先。MyBatis 自动配置带 `@ConditionalOnClass`，缺少运行时不会装配持久化。

| Bean 名 | 类型 | 装配条件（含默认值） | 可覆盖 | 典型用途 |
|---|---|---|---|---|
| `jobNodeId` | `String` | `@ConditionalOnMissingBean(name="jobNodeId")`；取 `plugin.job.node-id`，缺省按「运行时名称-随机后缀」生成 | 是 | 节点唯一标识 |
| `jobTaskScheduler` | `TaskScheduler`（`ThreadPoolTaskScheduler`） | `@ConditionalOnMissingBean`；池大小取 `pool.core-size`（默认 16） | 是 | 承载 `@Scheduled` |
| `jobScheduledAnnotationScanner` | `ScheduledAnnotationScanner` | `@ConditionalOnMissingBean` | 是 | 扫描 `@Scheduled` 并解析占位符 |
| `jobHandlerFactory` | `JobHandlerFactory` | `@ConditionalOnMissingBean` | 是 | `@Job` 处理器注册表 |
| `jobAnnotationScanner` | `JobAnnotationScanner` | `@ConditionalOnMissingBean` | 是 | 扫描 `@Job` 并登记任务 |
| `jobSyncBus` | `JobSyncBus` | `@ConditionalOnMissingBean` | 是 | 进程内事件总线 |
| `jobOperator` | `JobOperator`（`DefaultJobOperator`） | `@ConditionalOnMissingBean` | 是 | 治理唯一写入口 |
| `jobLeaderElector` | `LeaderElector` | `@ConditionalOnMissingBean` | 是 | 本地 Leader 状态 |
| `remoteHandlerRegistry` | `RemoteHandlerRegistry` | `@ConditionalOnMissingBean` | 是 | 执行器 handler 清单（单机/执行器恒空） |
| `jobSampleSeeder` | `JobAutoConfiguration.JobSampleSeeder`（静态内部类） | `@ConditionalOnMissingBean`；仅对 `InMemoryJobRepository` 补种 cron=`* * * * * *` 任务 | 是 | 内存仓库启动补种 |
| `inMemoryJobRepository` / `mybatisJobRepository` | `JobRepository` | MyBatis 存在时默认注册 MyBatis 版（构造时落入 `cluster.group`），核心按缺失契约回退内存 | 是 | 任务台账读写 |
| `emptyJobLogRepository` / `mybatisJobLogRepository` | `JobLogRepository` | 同上 | 是 | 执行日志查询侧 |
| `stdoutJobLogSink` / `mybatisJobLogSink` | `JobLogSink` | MyBatis 存在时默认注册；MyBatis 版按 `log.enabled`（默认 false）追加 `FileJobLogSink`；仅 DB 单 sink 时按 `log.async`（默认 true）决定是否包 `AsyncLogWriter`，DB+File 组合固定外包 `AsyncLogWriter` | 是 | 执行日志落地 |
| `inMemoryLeaderElectionResolver` / `mysqlLeaderElectionResolver` / `redisLeaderElectionResolver` | `LeaderElectionResolver` | 默认 `mybatis`；Redis 显式选择后优先；保留原 SPI 尝试与数据库回退 | 是 | Leader 抢占/续约 |
| `jobGovernanceService` / `jobManageController` | `JobGovernanceService` / `JobManageController` | `@ConditionalOnMissingBean` + SERVLET Web + `DispatcherServlet` + `manage.enable`（`matchIfMissing=true`，显式 false 才跳过） | 是 | 治理公共实现与 `/v2/job/**` HTTP 出口 |
| `jobSyncServer` | `SyncServer` | `role=SCHEDULER`；SPI 按协议候选（配置协议优先，兜底 tcp→websocket→udp→http→rsocket），`sync.in-memory=true` 抛 `UnsupportedOperationException` | 是 | 调度中心长链监听 |
| `jobSchedulerSyncBinder` | `SchedulerSyncBinder` | `role=SCHEDULER` | 是 | CMD 粘性单播 + 日志落库 |
| `jobGlueSyncService` | `GlueSyncService` | `role=SCHEDULER` | 是 | 脚本正文按版本推送 |
| `jobLeaderLoop` | `JobLeaderLoop` | `role=SCHEDULER`；装配前先 `tryAcquire` 选主，成功则 `markLeader` | 是 | 单秒扫描循环 |
| `jobClusterElectionHeartbeat` | `ClusterElectionHeartbeat` | `role=SCHEDULER`；按 `lease/3` 续约 | 是 | Leader 续约心跳 |
| `jobSyncClient` | `SyncClient` | `role=EXECUTOR`；`server-url` scheme 优先，兜底 rsocket→tcp→udp→websocket→http→socketio，无实现抛 `IllegalStateException` | 是 | 执行器长链客户端 |
| `jobExecutorSyncBinder` | `ExecutorSyncBinder` | `role=EXECUTOR` | 是 | 订阅 CMD / 上行日志 / 重连 |
| `jobExecutor` | `JobExecutor`（`destroyMethod="shutdown"`） | `role=EXECUTOR`；执行池由 `pool.virtual` 决定；聚合宿主全部 `JobAlarmNotifier` | 是 | 远端命令执行 |
| `jobSingleLeaderLoop` | `JobLeaderLoop` | `role=SINGLE`（`matchIfMissing=true`）；本机自认 Leader | 是 | 单机扫描循环 |
| `jobSingleClusterHeartbeat` | `ClusterElectionHeartbeat` | `role=SINGLE` | 是 | 单机续约心跳 |
| `jobSingleExecutor` | `JobExecutor`（`destroyMethod="shutdown"`） | `role=SINGLE`；消费本地 bus CMD | 是 | 本地命令执行 |
| `jobSingleLogBinder` | `LocalJobLogBinder` | `role=SINGLE`；把本地 `job-log` 事件接入 `JobLogSink`，否则单机日志进不了 `sys_job_log` | 是 | 单机日志桥 |

## 5. 完整配置

前缀 `plugin.job`（`JobProperties.PRE`），经 `@EnableConfigurationProperties(JobProperties.class)` 绑定；嵌套结构：`ClusterConfig` / `SyncConfig`（内含 `SchedulerConfig`、`ExecutorConfig`）/ `PoolConfig` / `LogConfig` / `ManageConfig` / `CacheConfig`。

### 5.1 配置总表

下表与 `JobProperties` 源码逐项核对一致（默认值即字段初始化值）。

| 配置路径 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `plugin.job.enable` | `boolean` | `true` | 模块总开关（`matchIfMissing=true`，引入即启用） |
| `plugin.job.role` | `Role` 枚举 | `SINGLE` | 进程角色：`SCHEDULER` / `EXECUTOR` / `SINGLE` |
| `plugin.job.executor-backend` | `String` | `task` | 单次执行后端，**已收敛为 `task`**（执行由 asynctask 底座承担：统一超时、可取消、进度、互斥键 `job:jobKey`，冲突记 `SKIPPED` 而非失败）。设 `legacy` 会打 WARN 且仍走底座；旧线程池执行分支已移除 |
| `plugin.job.node-id` | `String` | 无（自动推导） | 节点唯一标识，留空按「运行时名称-随机后缀」生成 |
| `plugin.job.cluster.group` | `String` | `default` | 作业归属分组，对应 `sys_job.sys_job_group`，Leader 只扫同组 |
| `plugin.job.cluster.resolver` | `String` | `mysql` | 选主实现键（大小写不敏感），非 `mysql` 走 SPI，取不到回落数据库实现 |
| `plugin.job.cluster.election-namespace` | `String` | 无（推导） | 选主租约命名空间，留空按 `spring.application.name` → `group` 推导 |
| `plugin.job.cluster.scan-interval-ms` | `long` | `1000` | 扫描间隔（下限 100ms，见 `JobLeaderLoop`） |
| `plugin.job.cluster.pre-read-ms` | `long` | `5000` | 预读时间窗 |
| `plugin.job.cluster.lease-seconds` | `int` | `15` | Leader 租约时长，心跳按 `lease/3` 续约 |
| `plugin.job.sync.in-memory` | `boolean` | `false` | 兼容字段；设 `true` 直接抛 `UnsupportedOperationException` 拒绝启动 |
| `plugin.job.sync.scheduler.listen-host` | `String` | `0.0.0.0` | 长链监听主机（`SINGLE` 下仅占位，不真实监听） |
| `plugin.job.sync.scheduler.listen-port` | `int` | `8081` | 长链监听端口（独立于 Web 端口） |
| `plugin.job.sync.scheduler.protocol` | `String` | `tcp` | 长链协议（tcp/websocket/udp/http/rsocket），须与执行器 `server-url` scheme 一致 |
| `plugin.job.sync.executor.server-url` | `String` | 无 | 调度中心长链地址，如 `tcp://10.0.0.11:8081` |
| `plugin.job.sync.executor.reconnect-base-ms` | `int` | `500` | 重连退避起点 |
| `plugin.job.sync.executor.reconnect-max-ms` | `int` | `30000` | 重连退避上限 |
| `plugin.job.pool.virtual` | `boolean` | `true` | `true` 用虚拟线程执行器（JDK 21+），`false` 回退平台线程池 |
| `plugin.job.pool.core-size` | `int` | `16` | 核心线程数（同时用于 `jobTaskScheduler` 池大小） |
| `plugin.job.pool.max-size` | `int` | `64` | 最大线程数（仅平台线程池） |
| `plugin.job.pool.queue-size` | `int` | `128` | 任务队列容量（仅平台线程池） |
| `plugin.job.log.enabled` | `boolean` | `false` | 是否追加文件日志 sink（仅 MyBatis 分支生效；无 MyBatis-Plus 时只有 stdout sink） |
| `plugin.job.log.base-path` | `String` | `./logs/job` | 文件日志根目录 |
| `plugin.job.log.async` | `boolean` | `true` | 是否异步写入 |
| `plugin.job.log.queue-size` | `int` | `4096` | 异步队列容量 |
| `plugin.job.log.cleanup-enabled` | `boolean` | `false` | 日志自动清理开关（本模块仅声明配置项，未装配定时清理任务；实际清理入口为 `POST /v2/job/log/cleanup`） |
| `plugin.job.log.cleanup-retention-days` | `int` | `30` | 日志保留天数（供上述清理入口使用） |
| `plugin.job.log.cleanup-cron` | `String` | `0 0 0 * * ?` | 清理 cron 表达式（声明项，同上未装配定时任务） |
| `plugin.job.manage.enable` | `boolean` | `true` | 是否暴露 `/v2/job/**` 治理接口（缺省开启，显式 `false` 才关闭；整组管理员权限） |
| `plugin.job.cache.enabled` | `boolean` | `false` | 是否启用扫描结果缓存 |
| `plugin.job.cache.ttl-ms` | `long` | `5000` | 缓存 TTL；开启后扫描相位最多滞后 TTL，要求严格相位精度请保持关闭 |

### 5.2 逐项配置示例

按功能分组给出每项的含义、默认值与 YAML 示例（键均为 `plugin.job` 下的真实字段）。

#### ① 基础开关与节点身份

```yaml
plugin:
  job:
    enable: true            # 是否启用模块；默认 true，引入即启用（matchIfMissing）
    role: SINGLE            # 进程角色；默认 SINGLE。可选 SCHEDULER / EXECUTOR / SINGLE
    node-id: job-node-1     # 节点唯一标识；默认留空，按「JVM 运行时名称(pid@主机名)-随机后缀」自动推导
```

#### ② 集群与选主（cluster.*）

```yaml
plugin:
  job:
    cluster:
      group: payment              # 作业归属分组，对应 sys_job.sys_job_group；默认 default。Leader 只扫同组任务
      resolver: mysql             # 选主实现 SPI 键（大小写不敏感）；默认 mysql。留空或取不到时回落数据库实现
      election-namespace: payment-app   # 选主租约命名空间；留空按 spring.application.name → group → default 推导
      scan-interval-ms: 1000      # 扫描间隔毫秒；默认 1000，运行下限 100ms（JobLeaderLoop 兜底）
      pre-read-ms: 5000           # 预读时间窗毫秒；默认 5000，扫描窗上界 = 当前数据库相位 + 本值
      lease-seconds: 15           # Leader 租约秒数；默认 15，心跳按 lease/3 续约（下限 1 秒）
```

#### ③ 长链同步（sync.*，集群模式专用）

```yaml
plugin:
  job:
    sync:
      in-memory: false            # 兼容字段；默认 false。设 true 直接抛 UnsupportedOperationException 拒绝启动
      scheduler:                  # 调度端（role=SCHEDULER 时真实监听；SINGLE 仅占位）
        listen-host: 0.0.0.0      # 监听主机；默认 0.0.0.0
        listen-port: 8081         # 监听端口；默认 8081，独立于 Web 端口
        protocol: tcp             # 长链协议；默认 tcp。可选 tcp/websocket/udp/http/rsocket
      executor:                   # 执行器端（role=EXECUTOR 时生效）
        server-url: tcp://10.0.0.11:8081   # 调度中心地址；EXECUTOR 必填，scheme 须与 scheduler.protocol 一致
        reconnect-base-ms: 500    # 重连退避起点毫秒；默认 500
        reconnect-max-ms: 30000   # 重连退避上限毫秒；默认 30000
```

#### ④ 执行线程池（pool.*）

```yaml
plugin:
  job:
    pool:
      virtual: true       # 默认 true：虚拟线程执行器（JDK 21+，无 max/queue 限制）；false 回退平台线程池
      core-size: 16       # 核心线程数；默认 16，同时决定 jobTaskScheduler 池大小
      max-size: 64        # 最大线程数；默认 64，仅平台线程池（virtual=false）生效
      queue-size: 128     # 任务队列容量；默认 128，仅平台线程池（virtual=false）生效
```

#### ⑤ 执行日志（log.*）

```yaml
plugin:
  job:
    log:
      enabled: false                # 是否追加文件日志 sink；默认 false。仅 MyBatis 分支生效
      base-path: ./logs/job         # 文件日志根目录；默认 ./logs/job
      async: true                   # 是否异步写入；默认 true。DB+File 双 sink 组合固定异步
      queue-size: 4096              # 异步队列容量；默认 4096
      cleanup-enabled: false        # 日志自动清理开关；默认 false。声明项：本模块未装配定时清理任务
      cleanup-retention-days: 30    # 日志保留天数；默认 30，供清理入口 POST /v2/job/log/cleanup 使用
      cleanup-cron: "0 0 0 * * ?"   # 清理 cron；默认每日 0 点（声明项，同上未装配定时任务）
```

#### ⑥ 治理接口（manage.*）

```yaml
plugin:
  job:
    manage:
      enable: true    # 是否暴露 /v2/job/** 治理 HTTP 接口；缺省开启。需 Servlet Web + spring-webmvc 同时在位
```

#### ⑦ 扫描缓存（cache.*）

```yaml
plugin:
  job:
    cache:
      enabled: false   # 扫描结果缓存开关；默认 false（每拍真实查库，相位最准）
      ttl-ms: 5000     # 缓存 TTL 毫秒；默认 5000。≤0 或未开启 enabled 时视为未启用（回落 NoopScanCache）
```

### 5.3 完整 YAML 示例

单机 `SINGLE` 模式（默认角色，零中间件即可运行；下面列出全部可调项，实际只需覆盖与默认不同的部分）：

```yaml
spring:
  application:
    name: order-service

plugin:
  job:
    enable: true
    role: SINGLE
    node-id: ""                 # 留空自动推导；多实例共享日志排查时建议显式指定
    cluster:
      group: default            # 与 @Job(group=...) 保持一致
      resolver: mysql           # 有 MyBatis-Plus 时默认数据库行锁选主
      election-namespace: ""    # 留空按 spring.application.name 推导
      scan-interval-ms: 1000
      pre-read-ms: 5000
      lease-seconds: 15
    sync:
      in-memory: false
      scheduler:
        listen-host: 0.0.0.0
        listen-port: 8081
        protocol: tcp
      executor:
        server-url: ""
        reconnect-base-ms: 500
        reconnect-max-ms: 30000
    pool:
      virtual: true
      core-size: 16
      max-size: 64
      queue-size: 128
    log:
      enabled: true
      base-path: ./logs/job
      async: true
      queue-size: 4096
      cleanup-enabled: false
      cleanup-retention-days: 30
      cleanup-cron: "0 0 0 * * ?"
    manage:
      enable: true              # 开启后暴露 /v2/job/**，务必置于鉴权之后
    cache:
      enabled: false
      ttl-ms: 5000
    # 时钟同步（默认关闭）：多台服务器各自对同一时间源校时，不做集中广播；
    # 改系统时钟需要管理员/root 权限，失败会抛出并让台账记 FAILED
    time-sync:
      enabled: false
      address: ntp.aliyun.com        # host 或 host:port，留空用 TimeUtils 默认服务器
      cron: "0 0/30 * * * ?"         # 每 30 分钟
```

引擎切换：`plugin.job.engine` 缺省 `local`（进程内 LeaderLoop 链路，行为与历史一致）。
设为外部引擎名（如 `powerjob`，由 `spring-support-job-powerjob-starter` 提供）时，
本地 LeaderLoop / 执行器 / 重复派发全部关闭，任务定义仍以本模块 `sys_job` 台账为唯一控制面；
引擎名不存在或装配不一致时启动失败，不静默回落。

集群 `SCHEDULER` + `EXECUTOR` 拆分示例（两端 `cluster.group` 必须一致；执行器 `server-url` 的 scheme 须与调度端 `protocol` 一致）：

```yaml
# ---- 调度中心（只扫描 + 派发，不执行）----
plugin:
  job:
    role: SCHEDULER
    cluster:
      group: payment
      lease-seconds: 15
    sync:
      scheduler:
        listen-port: 8081
        protocol: tcp
---
# ---- 执行器（只消费命令 + 上行日志，可多实例）----
plugin:
  job:
    role: EXECUTOR
    cluster:
      group: payment
    sync:
      executor:
        server-url: tcp://10.0.0.11:8081
        reconnect-base-ms: 500
        reconnect-max-ms: 30000
    pool:
      virtual: true
```

### 5.4 生产注意事项

- **持久化实现已并入核心**：宿主持有 MyBatis/数据源运行时（本模块对 `spring-support-mybatis-starter` 为 `provided`）时自动注册三个 `MapperFactoryBean`，不补扫描内部包；数据库驱动由部署壳提供。缺少 MyBatis 时按设计回退内存台账。
- **治理接口缺省开启（管理员权限）**：`sys_job` 是全局资源（无归属列），`/v2/job/**` 整组要求管理员权限；缺省装配，需要时显式 `manage.enable=false` 关闭，不要裸暴露。
- **两处「分组」不要混**：作业分组 `cluster.group`（对应 `sys_job.sys_job_group`，`@Job(group=...)` 必须与之相等，否则任务登记成功却永不被派发）与选主租约键 `cluster.election-namespace`（同一集群所有节点必须一致，通常留空按应用名推导）是两个概念；后者不一致会分裂成多个各自当 Leader 的集群。
- **协议两端一致**：调度端 `sync.scheduler.protocol` 与执行器 `server-url` 的 scheme 必须一致，否则执行器「连得上但注册不进去」，调度端执行器列表恒为空。
- **相位精度取舍**：`scan-interval-ms` 运行下限 100ms；开启 `cache.enabled` 后扫描相位最多滞后 `cache.ttl-ms`，强实时（秒级以内）场景请保持缓存关闭。
- **虚拟线程需要 JDK 21+**：`pool.virtual=true`（默认）在低版本 JDK 上不可用或需限流时，显式设 `false` 回退平台线程池（core/max/queue 生效）。
- **日志清理是手动入口**：`log.cleanup-*` 仅是声明配置，本模块未装配定时清理任务；生产上请自建定时任务或周期调用 `POST /v2/job/log/cleanup?retentionDays=30`（需 `manage.enable=true`）。
- **节点标识稳定性**：`node-id` 留空时每次重启都会生成新随机后缀；若需要跨重启稳定的节点身份（日志追溯、执行器台账），请显式配置固定值并保证集群内唯一。
- **不要配置 `sync.in-memory: true`**：该兼容字段会直接抛 `UnsupportedOperationException` 拒绝启动，集群同步必须使用真实 `SyncServer` / `SyncClient` 协议实现。
- **数据表自建**：合并后的 `db/init/V1.0__init_all_job.sql` 提供原三张表的初始化资源；MyBatis 缺失时不会装配持久化，也没有内存之外的表结构。

## 6. 使用方式

Maven 坐标：

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-job-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

最小启用示例（`SINGLE` 单机，零中间件，不配即用）——声明任务后，`JobAnnotationScanner` 登记处理器并 upsert `JobDefinition`，`JobLeaderLoop` 每秒扫描到期任务，经 `JobSyncBus` 交给 `JobExecutor` 执行，日志经 `LocalJobLogBinder` 落 `JobLogSink`：

```java
@Component
public class DemoJobHandler {

    @Job(value = "demo", desc = "演示任务", cron = "0/5 * * * * ?", group = "default")
    public void run() { System.out.println("hello demo"); }
}
```

零配置即可启用（`role` 缺省即 `SINGLE`），仅需保证 `@Job(group=...)` 与 `plugin.job.cluster.group`（默认 `default`）一致。

集群模式（两端 `cluster.group` 必须一致；执行器 `server-url` 的 scheme 须与调度端 `protocol` 一致）：

```yaml
# 调度中心
plugin:
  job:
    role: SCHEDULER
    cluster:
      group: payment
    sync:
      scheduler:
        listen-port: 8081
        protocol: tcp
---
# 执行器
plugin:
  job:
    role: EXECUTOR
    cluster:
      group: payment
    sync:
      executor:
        server-url: tcp://10.0.0.11:8081
```

开启 `plugin.job.manage.enable=true` 后暴露 `JobManageController`（`@RequestMapping("/v2/job")`，整组管理员权限）：`GET /v2/job/page | /list | /detail/{jobKey} | /summary | /executors | /nodes | /metrics | /log/page | /log/content | /log/trend | /log/failure-top | /log/duration-stats | /log/cleanup/preview | /glue/engines`，`POST /v2/job/save | /trigger | /log/cleanup`，`PUT /v2/job/schedule | /status`，`DELETE /v2/job/{jobKey}`。

依赖与扩展说明：

| 依赖 | 作用域 | 缺失时的行为 |
|---|---|---|
| `spring-support-mybatis-starter` | provided（宿主按需） | 缺失时 MyBatis 自动配置不装配，回退内存任务仓库/控制台日志/进程内选主；默认实现为 MyBatis |
| `spring-boot-starter-data-redis` | provided（宿主按需） | 仅设置 `cluster.resolver=redis` 并具备 Redis 运行时时启用 Redis 租约，否则走默认 MyBatis 或兜底 |
| `spring-webmvc` | 编译期契约由父级提供 | 非 Web 应用不装配 `/v2/job/**`，进程内 `JobOperator` 仍可用 |
| `utils-support-network-starter` / `utils-support-rsocket-starter` | compile（必需） | 无 `SyncServer` / `SyncClient` 协议实现，集群模式启动抛 `IllegalStateException` |
| `spring-support-common-starter` | compile（必需） | 服务信息注册与日志基础设施 |
| `spring-support-swagger-starter` / `lombok` | 文档运行时 / 父级编译期 | job 自带启动类，显式提供 Swagger；Lombok 只在编译期使用 |

> 数据库调度宿主只需引入 `spring-support-job-starter`，并自行提供 MyBatis/数据源运行时（`spring-support-mybatis-starter` 为 provided）；不再有独立持久化扩展坐标，也不扫描内部 Mapper 包。

## 7. 使用场景

- **适用** · 单体应用进程内定时任务：默认 `SINGLE`，零中间件，`@Job` / `@Scheduled` 双入口开箱即用。
- **适用** · 多实例部署、任务不可重复执行：`SCHEDULER` + `EXECUTOR` 拆分，Leader 单点扫描 + 粘性单播，天然去重；执行器可弹性扩缩，注册/心跳/断线重连内置。
- **适用** · 需要运行期改 cron、启停、手动触发、查看执行器与日志：`JobOperator` 进程内入口，HTTP 出口按管理员权限显式开启。
- **适用** · 失败重试 / 执行超时 / 失败告警：台账字段 `fail_retry` / `retry_interval` / `execute_timeout` / `alarm_*` 随命令负载下发。
- **不适用 / 慎用** · 海量任务分片广播：当前派发是粘性单播去重模型，无 broadcast / shard 语义。
- **不适用 / 慎用** · 强实时（秒级以内）触发：扫描粒度秒级（`scan-interval-ms` 下限 100ms），且开 `cache.enabled` 后相位最多滞后 `cache.ttl-ms`。

与相邻模块的取舍：本模块长链同步直接使用 utils 层 `SyncClient` / `SyncServer`，不接 `spring-support-sync-starter` 的自动配置；`JobSyncBus` 是进程内事件总线，不是 `spring-support-dispatcher-starter` 的消息队列；任务派发走长链同步，不走 `spring-support-rpc-starter` 的 RPC 代理。

## 8. 扩展点

SPI 注册位于 `META-INF/extensions/<接口全限定名>`（内容格式 `alias=实现类全限定名`）：

| SPI 接口 | 已注册 alias → 实现 | 说明 |
|---|---|---|
| `dispatch.JobRepository` | `in-memory` / `memory` → `InMemoryJobRepository` | MyBatis 版由装配侧显式注册，不占 SPI 键 |
| `log.JobLogSink` | `stdout` / `console` → `StdoutJobLogSink`；`file` → `FileJobLogSink` | `MybatisJobLogSink` 由装配侧组合 |
| `log.JobLogRepository` | `none` / `noop` → `NoopJobLogRepository` | MyBatis 版走显式装配 |
| `com.chua.starter.job.mybatis.cache.JobScanCache` | `none` / `noop` / `off` → `NoopScanCache`；`memory` / `ttl` → `ScanCache` | 已并入核心，对应 `cache.enabled` 开关；MyBatis 缺失时自动配置不装配 |
| `glue.GlueSynthesizer` | `java` → `JavaGlueSynthesizer`；`default` / `plain` / `passthrough` → `PassThroughGlueSynthesizer` | 片段合成，键取不到回落透传 |
| `cluster.LeaderElectionResolver` | `in-memory` → 内存；`mysql` / `mybatis` → `MysqlLeaderElectionResolver`；`redis` → `RedisLeaderElectionResolver` | 默认 `mybatis`；数据库/Redis 实现均为 provided，缺运行时或取不到键时回落内存/数据库路径 |
| `SyncServer` / `SyncClient` | 由 utils 层提供（tcp / websocket / udp / http / rsocket / socketio） | 协议候选顺序见第 4 节 |

自定义实现注册方式：
1. **Spring Bean 覆盖（推荐）**：所有默认实现都带 `@ConditionalOnMissingBean`，声明同类型 Bean 即可替换默认实现，无需改注册文件，例如自定义 `JobLogSink`（日志进 Kafka 等）、`LeaderElectionResolver`（Etcd 选主）、`JobRepository`。
2. **SPI 文件注册**：实现接口并提供**无参构造**（依赖注入型实现也可由扩展自动配置创建 Bean），在实现模块的 `META-INF/extensions/<接口全限定名>` 登记 `alias=实现类全限定名`。本模块按 `cluster.resolver` 选择内置选主键；其他仓库或日志扩展使用 Bean 覆盖。
3. **失败告警通道**：宿主注册一个或多个 `JobAlarmNotifier` Bean，`jobExecutor` / `jobSingleExecutor` 自动聚合为 `CompositeJobAlarmNotifier`，按台账 `alarmType`（EMAIL / WEBHOOK）路由投递。
4. **脚本引擎**：实现 `GlueSynthesizer`，`engine()` 返回新引擎名并登记 SPI；台账 `retryCallbackBean` / `exceptionCallbackBean` 可指向已注册的 `@Job` 处理器，失败重试前 / 异常时回调。

## 9. 常见问题

- **数据库任务没有持久化？** MyBatis 实现已并入本模块，但运行时依赖为 `provided`：确认宿主持有 MyBatis/数据源并暴露 `SqlSessionFactory`，同时检查数据源、驱动及 `plugin.job.enable`。缺少 MyBatis 时按设计回退内存台账。
- **没有 `/v2/job/**` 治理端点？** 需同时满足三个条件：Servlet Web 应用 + classpath 有 `spring-webmvc`（`DispatcherServlet`）+ 未显式 `enable=false`（缺省开启）。缺一则 `jobGovernanceService` / `jobManageController` 均不装配；进程内 `JobOperator` 不受影响。
- **任务登记成功了，却永远不被派发？** 检查两层「分组」概念：`@Job(group=...)` / `sys_job.sys_job_group` 必须等于 `plugin.job.cluster.group`（Leader 只扫同组任务）；选主租约键 `cluster.election-namespace` 是另一概念，同集群所有节点取值必须一致（通常留空按 `spring.application.name` 推导），否则会分裂成多个各自当 Leader 的集群。另注意 `@Job` 方法必须无参、`value` 全局唯一，触发方式优先级 cron > fixedDelay > fixedRate。
- **Spring Boot 4 兼容性？** 核心和扩展均通过 `META-INF/spring/...AutoConfiguration.imports` 登记 `@AutoConfiguration`，按扩展在前、核心兜底在后的顺序装配；生命周期使用 `jakarta.annotation`。`pool.virtual=true`（默认）依赖 JDK 21+ 虚拟线程，需限流时可设 `false` 回退平台线程池。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 4 处 ConditionalOnProperty，job 另含 role/cluster.resolver 分流） | 支持 | `plugin.job.enable`（`JobAutoConfiguration` 类级，matchIfMissing）、`plugin.job.manage.enable`（治理端点 Bean 级，matchIfMissing=true 缺省开启 + Servlet Web 双条件）、`plugin.job.role`（SCHEDULER/EXECUTOR/SINGLE 分流，SINGLE 缺省）、`plugin.job.cluster.resolver=redis`（Redis 选主实现，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/job |
| SPI 提供（索引文件 cache×0、cluster×0、dispatch×0、glue×0、log×0、log×0) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `plugin.job.enable` | `@ConditionalOnProperty(prefix="plugin.job", name="enable", havingValue="true", matchIfMissing=true)`（`JobAutoConfiguration` 类级总开关；Redis/Mybatis 扩展子配置同键重申） | 开启（不配置即装配） |
| `plugin.job.manage.enable` | `@ConditionalOnProperty(prefix="plugin.job", name="manage.enable", havingValue="true", matchIfMissing=true)`（治理服务与控制器两 Bean，缺省开启，另需 Servlet Web + `DispatcherServlet` 类） | 开启（装配 `/v2/job/**` 治理端点；显式 `false` 才关闭，进程内 `JobOperator` 不受影响） |
| `plugin.job.role` | 按值分流：`SCHEDULER` / `EXECUTOR` 无 matchIfMissing，`SINGLE` 带 `matchIfMissing=true`（未配置此键即单机模式独占装配） | `SINGLE`（单机自调度+自执行装配） |
| `plugin.job.cluster.resolver` | `@ConditionalOnProperty(prefix="plugin.job", name="cluster.resolver", havingValue="redis")`（`JobRedisAutoConfiguration` 选主实现 Bean，无 matchIfMissing，另需 Redis 类与 `StringRedisTemplate` 唯一） | 非 redis（走配置的 resolver 缺省实现，`redis` 仅显式选时装配） |

