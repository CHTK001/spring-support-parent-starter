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
| `TaskDistributionController` | spring asynctask（taskdistribution 子包） | 工作端提交/查询/管理端点 |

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

## 7. 验收探针

- `temp/asynctask-context-probe/TaskDistributionContextProbe`：12/12（真 Spring 上下文、`dispatch` 执行、缺执行器、提交端点闸门）。
- `temp/asynctask-dispatch-probe/HttpDispatchProbe`：7/7（真 JDK HttpServer、令牌、轮询、路由）。
- `temp/asynctask-dispatch-probe/ScatterSyncProbe`：7/7（真实 `DefaultScatterServiceDiscovery`，只同步 http 业务条目、跳过本机/组网条目、下线摘除）。
