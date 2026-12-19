# 任务派发架构（asynctask + taskdistribution + scatter）

> 适用：`spring-support-asynctask-starter`（装配层） / `utils-support-asynctask-starter`（`dispatch` 子包） / `spring-support-scatter-starter`（发现）。

## 1. 角色与归属

| 角色 | 所在模块 | 职责 |
|---|---|---|
| `TaskEngine` | utils asynctask | 一次任务的状态机、取消、进度、超时、重播、任务链 |
| `dispatch` 处理器 | utils asynctask `dispatch` 包 | 任务类型入口：解析参数、提交派发、等待结果 |
| `RoutingTaskDispatchClient` | utils asynctask `dispatch` 包 | 本机 / 远端二选一 |
| `LocalTaskDispatchClient` | utils asynctask `dispatch` 包 | 提交到本机任务分发框架 |
| `HttpTaskDispatchClient` | utils asynctask `dispatch` 包 | 提交到远端工作端 HTTP 端点并轮询 |
| `ScatterNodeSynchronizer` | spring asynctask（taskdistribution 子包） | 把 scatter 发现的 http 业务端点同步进 `NodeTable` |
| `NodeTable` / `TaskManager` / `DispatcherProvider` | utils common `taskdistribution` | 节点表、任务状态、优先级派发 |
| `TaskExecutorDispatcherListener` | utils asynctask `dispatch` 包 | 把派发器取出的任务交给 `TaskExecutor` |
| `TaskDistributionController` | spring asynctask（taskdistribution 子包） | 工作端提交/查询/管理端点、结果写回入口 `/task/result` |
| `NodeType` / `NodeMeta.nodeType` | utils common `taskdistribution.node` | 节点角色：`DISPATCH` / `EXECUTE` / `BOTH`（缺省），选节点时排除不可执行节点 |
| `ResultJournal` / `ResultWriteBack` | utils common `taskdistribution.journal` | 执行端待写回结果流水（memory/file）+ 退避重试写回派发节点，成功即删 |

## 2. 拓扑

```mermaid
flowchart LR
    subgraph P["发布端（job / API / 任意调用方）"]
        J["Job / 业务调用"] --> E["TaskEngine"]
        E --> H["dispatch 处理器"]
        H --> R{"RoutingTaskDispatchClient"}
    end

    subgraph D["发现面（可选）"]
        S["scatter 成员表"] --> N["ScatterNodeSynchronizer"]
        N --> T["NodeTable"]
    end

    subgraph W["工作端（同集群实例）"]
        P2["POST /v2/taskdistribution/task/submit"] --> L["LocalTaskDispatchClient"]
        L --> M["TaskManager + DispatcherProvider"]
        M --> X["TaskExecutor（按 taskType）"]
        X --> M
    end

    R -->|"无远端目标"| L
    R -->|"targetNodeId / tags / remote=true"| C["HttpTaskDispatchClient"]
    C -->|"HTTP + X-Task-Token"| P2
    T -.-> C
    M -.->|"GET /task/{id} 轮询"| H
```

- 没有装配 scatter 时，`NodeTable` 只来自静态 `plugin.taskdistribution.nodes[]`。
- 装了 `spring-support-scatter-starter` 时，`ScatterNodeSynchronizer` 同时监听 `ServiceDiscoveryListener` 的 ADD/UPDATE/REMOVE 事件做增量同步（REMOVE 直接注销），并每 5s 全量对账一次；只登记 `protocol=http` 业务端点（`serverId` 即 `targetNodeId`，端口是 `server.port`），本机业务条目 `nodeId:http` 跳过。
- **结果推送**：本机 `LocalTaskDispatchClient` 以前传 `null` 回调，`status()` 只能轮询；现已订阅 `TaskStateListener.onCompleted` 并以 `TaskCallback.onResult` 兜底，完成即把快照推入缓存，`await()` 不再等下一轮轮询。远端工作端的结果仍由发布端轮询 `GET /task/{id}` 读取（`pushedResults` 只是本机完成快照，不跨进程推送）。
- **不静默回落**：显式选了远端但不可达时直接失败，不偷偷改跑本机。

## 3. 一次 `dispatch` 的时序

```mermaid
sequenceDiagram
    participant Caller as job/调用方
    participant Engine as TaskEngine
    participant Handler as dispatch 处理器
    participant Route as Routing 客户端
    participant Http as Http 客户端
    participant Worker as 工作端端点
    participant Exec as TaskExecutor

    Caller->>Engine: run(TaskSpec("dispatch").param(json))
    Engine->>Handler: execute(ctx)
    Handler->>Route: submit(request)
    alt 本机
        Route->>Engine: 本机任务提交
        Engine->>Exec: TaskExecutor.execute
        Exec-->>Route: TaskStateListener.onCompleted 推送快照
    else 远端
        Route->>Http: submit(request)
        Http->>Worker: POST /task/submit
        Worker-->>Http: {taskId, PENDING}
        loop 轮询到终态或超时
            Handler->>Http: status(taskId)
            Http->>Worker: GET /task/{id}
            Worker-->>Http: {status, result}
        end
    end
    Handler-->>Engine: TaskResult(成功/失败 + 派发快照)
    Engine-->>Caller: run 返回
```

## 4. 路由规则

| 请求 | 走向 |
|---|---|
| `remote=false`（默认）且无 `targetNodeId` / `tags` | 本机 |
| `targetNodeId` 命中在线工作端 | 该远端 |
| `tags` + `strategy` 命中工作端 | 选中的远端 |
| `remote=true` 但无可用工作端 | 失败：`没有可用的工作端节点` |
| 远端目标不可达 | 失败，不回退本机 |

令牌：配置 `plugin.taskdistribution.token` 后，`POST /task/submit` 必须带 `X-Task-Token`；未配置令牌时只接受本机回环地址。

## 5. 与 job `dispatchMode` 的边界

job 的 `LOCAL` / `REMOTE`（`sys_job_dispatch_mode`）是**执行器命令通道**（同步通道下发 job 命令、执行器上报），与本文的「任务级派发」不是同一条链路：

- job 的 `REMOTE` 不改变执行节点，仍是既有 sync/执行器通道；
- asynctask 的 `dispatch` 是任务级路由，工作端必须注册同名 `TaskExecutor`；
- 两条通道**不合并**，避免同一能力出现两份实现。

## 6. 配置速查

| 配置 | 默认 | 说明 |
|---|---|---|
| `plugin.taskdistribution.enabled` | true | 关闭后不装配任务分发与 `dispatch` 处理器 |
| `plugin.taskdistribution.store-type` | memory | memory / file / db |
| `plugin.taskdistribution.token` | 空 | 工作端提交令牌；空时仅回环可提交 |
| `plugin.taskdistribution.nodes[]` | 空 | 静态工作端（node-id/host/port/tags/weight） |
| `plugin.taskdistribution.scatter-enabled` | true | 装了 scatter 时自动同步 http 业务端点 |
| `plugin.taskdistribution.scatter-service-path` | 空 | 空 = 用本机 scatter 的 servicePath |
| `plugin.taskdistribution.scatter-refresh-millis` | 5000 | 发现全量对账周期（事件订阅为增量推送，订阅失败时只剩这一条） |
| `plugin.taskdistribution.connect-timeout-ms` | 5000 | 远端连接/请求超时 |
| `plugin.taskdistribution.type` | `BOTH` | 本机角色：`DISPATCH` / `EXECUTE` / `BOTH` |
| `plugin.taskdistribution.nodes[].type` | `BOTH` | 静态节点角色；`DISPATCH` 节点不会被选为工作端 |
| `plugin.taskdistribution.source-url` | 空 | 派发节点对外地址；非空时工作端执行完写回 `{source-url}/v2/taskdistribution/task/result` |
| `plugin.taskdistribution.journal-store-type` | 空（复用 store-type） | 待写回流水：memory / file（db 按 file 处理） |
| `plugin.taskdistribution.journal-path` | `{store-path}/results/` | 流水目录（file 时生效） |
| `plugin.taskdistribution.write-back-interval-ms` | 2000 | 写回扫描周期 |
| `plugin.taskdistribution.write-back-base-backoff-ms` | 5000 | 失败基础退避 |
| `plugin.taskdistribution.write-back-max-backoff-ms` | 300000 | 失败最大退避 |

## 7. 验收探针

- `temp/asynctask-context-probe/TaskDistributionContextProbe`：14/14（真 Spring 上下文、`dispatch` 执行、缺执行器、提交端点闸门；`/meta` 的 `nodeType` 与 `/node/list` 的节点 `nodeType`）。
- `temp/asynctask-dispatch-probe/HttpDispatchProbe`：7/7（真 JDK HttpServer、令牌、轮询、路由）。
- `temp/asynctask-dispatch-probe/ScatterSyncProbe`：7/7（真实 `DefaultScatterServiceDiscovery`，只同步 http 业务条目、跳过本机/组网条目、下线摘除）。
- `temp/task-writeback-probe/WriteBackProbe`：11/11（在线即达、掉线保留并退避、跨重启保留、派发节点恢复后补写并删流水）。
- `temp/task-writeback-probe/SelfDispatchProbe`：9/9（同机自派发真实 HTTP：提交 → 执行 → 写回 `/task/result` → 派发侧收口 SUCCESS，`applied=true`，流水清空）。
- `temp/task-writeback-probe/TwoContextProbe`：15/15（两个独立 Spring 上下文 + 两套端口 + 真实 HTTP：跨节点提交与写回收口；停派发端端口后写回失败落文件流水；重开流水仍保留；派发端恢复后补写成功并删流水）。
- `temp/task-writeback-probe/TwoJvmProbe`：15/15（driver 拉起两个独立 JVM：跨进程提交/写回收口；强杀派发端 JVM 后落文件流水；重启派发端后补写并删流水）。该探针发现并修复「结果早于任务登记到达被丢弃」竞态。

## 8. 结果写回与节点类型（2026-12-16 定版）

**主路径是「执行端写回」**，轮询 `GET /task/{id}` 只作兼容与人工查询。

```mermaid
flowchart LR
    subgraph A["派发节点（type=DISPATCH/BOTH）"]
        S["submit"] --> SH["影子任务 PENDING→RUNNING"]
        RE["POST /task/result"] --> SH2["收口 SUCCESS/FAILED 并清持久化"]
    end
    subgraph B["执行节点（type=EXECUTE/BOTH）"]
        SUB["/task/submit"] --> EX["TaskExecutor 执行"]
        EX --> J["ResultJournal 落流水"]
        J --> WB["ResultWriteBack 退避重试"]
    end
    S -->|"HTTP + sourceNodeId/sourceUrl"| SUB
    WB -->|"写回成功才删流水"| RE
```

- **节点类型**：`DISPATCH` 不能被选为工作端（`NodeTable.matchByTags` 过滤 `canExecute()`），`EXECUTE` 不参与派发；缺省 `BOTH`，现有部署行为不变。节点类型仍由 `plugin.taskdistribution.type` 与 `nodes[].type` 配置；读取它的 `/meta`、`/node/list` 管理端点已于 2026-12-18 随人机管理面退役删除，排障改看启动日志的 `任务分发初始化完成, nodeId: …` 与 `TaskDistributionProperties`。
- **执行端持久化**：结果先落 `ResultJournal`（`file` 时跨重启），写回成功才删除；派发节点掉线时按指数退避重试，不丢结果。
- **派发端持久化**：远端提交时在本地建**影子任务**（持 PENDING→RUNNING），状态与结果由 `TaskStore` 落盘；收到写回后 `TaskManager.handleResult` 收口为终态并 `store.removeTask`（完成即删在途持久化，重启恢复只针对 PENDING/RUNNING）。
- **幂等**：同一 taskId 重复写回只更新终态，控制器返回 `applied` 表示派发侧是否有对应任务。
- **早到结果必须缓冲**：执行端可能快于派发端登记影子任务，`TaskManager.handleResult` 未命中时先入早到缓冲（上限 1024），`addTask` 登记后补投——否则派发侧任务会永远停在 RUNNING（`TwoJvmProbe` 实测复现并修复）。
- **前提**：跨机写回必须配置 `source-url`（执行端不知道派发节点地址就无法回写）；未配置时退回轮询方式。

## 9. 机器入口与多实例部署实测（2026-12-18）

**机器入口（无平台身份，按 `X-Task-Token` 或本机回环鉴权）**：`POST /task/submit`、`POST /task/result`、`GET /task/{taskId}/status`、`POST /task/{taskId}/cancel`——**只有这四个**（2026-12-18 退役后）。它们的三个 POST 路径默认进 CSRF 豁免（`OauthSecurityProperties.Csrf.ignorePaths`），否则远端工作节点不带 double-submit 会被 403。原管理台入口（`/task/list`、`/task/{taskId}`、取消/暂停/恢复、`/node/list`、`/meta`、`/stream`）已随人机管理面删除，人类侧改用 `/v2/asynctask/**`。

两个必踩点（本次 Docker 双实例实测）：

1. **UA 守卫**：`HttpTaskDispatchClient` 原不发 `User-Agent`，JDK 默认 `Java-http-client/x` 命中宿主 `UserAgent.isCrawler`（实现是 `contains("http")` 这类粗糙判定）→ 远端恒定 **403 请求被识别为爬虫客户端**。客户端现固定发送 `Mozilla/5.0 (compatible; chua-task-dispatch/1.0)`；**自定义 UA 里不能出现 `http` 字样**（如 `+https://...`），否则仍被判爬虫。
2. **状态查询鉴权**：`GET /task/{taskId}` 是管理员端点，机器客户端轮询必 403（提交成功也会报「查询任务状态失败」）。客户端改用令牌入口 `/task/{taskId}/status`。
3. **超时**：`plugin.taskdistribution.connect-timeout-ms` 同时用作请求超时；容器冷启动首个请求实测 3.2s，默认 5s 偏紧，多实例部署建议 ≥10s。

**最低可复跑形态**（不依赖完整业务宿主）：

- 最小宿主只引 `spring-support-asynctask-starter` + `spring-support-mybatis-starter` + `spring-support-dispatcher-starter` + 一个 `TaskExecutor` Bean（`taskType=demo`），`taskdistribution.store-type=memory`。
- 两实例同连一个 MariaDB（`sys_async_task` 由 `db/init` 建表），`nodes[]` 互指对方；**容器内互访的 host 必须是容器名**（自建 bridge 的别名只在 `NetworkingConfig.EndpointsConfig` 下注册）。
- 断言口径：远端派发 `workerNodeId` 必须是对端节点且结果为对端产生；**对端停机时远端派发直接失败、不得回落本机**（本机派发仍需 SUCCESS 作对照）。
- 证据与步骤：`D:\ch\验收报告\07-平台能力\任务分发多实例部署验收\任务分发多实例部署验收.md`。
