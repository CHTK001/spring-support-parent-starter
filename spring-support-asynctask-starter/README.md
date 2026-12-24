# spring-support-asynctask-starter

异步任务底座的 Spring 装配层：**处理器扫描、事件桥、SSE 进度流、查询接口**。

核心在 `utils-support-asynctask-starter`（纯 Java）；本模块只做装配，不实现执行语义。

- 前缀 `plugin.asynctask`
- 自动配置：`AsyncTaskAutoConfiguration` / `AsyncTaskBridgeConfiguration` / `AsyncTaskConfiguration`（`META-INF/spring/...AutoConfiguration.imports`）
- 依赖：`utils-support-asynctask-starter`（compile）、`spring-support-common-starter`、`spring-support-socket-starter`（Socket 契约，可空）、`spring-webmvc`（provided）

## 1. 装配了什么

| Bean | 类型 | 条件 | 说明 |
|---|---|---|---|
| `taskEngine` | `TaskEngine` | `@ConditionalOnMissingBean` | 宿主可整体替换 |
| `asyncTaskEventBridge` | `AsyncTaskEventBridge` | 引擎在位 | 引擎事件 → Spring 事件 + Socket 广播 |
| `asyncTaskListenerBinder` | 内部 | 引擎在位 | 把容器里的 `TaskListener` 挂到引擎 |
| `AsyncTaskController` | REST | Servlet Web | 查询 / 取消 / 处理器清单 / 统计 |
| `AsyncTaskSseController` | SSE | Servlet Web + `push.sse=true` | `GET /v2/asynctask/stream?taskId=` |
| `LazyTaskService` | 内存注册表 | 自动配置 | Lazy 聚合任务、保留批次与统计（`/v2/task/lazy/**`；上限 64 任务 / 每任务 20 批次） |
| `LazyTaskController` | REST | 自动配置 | SPI 插件/转换器发现、任务创建/投递/peek/flush/batches/关闭/移除、一次性聚合 |

## 2. 注册处理器

```java
@Component
@AsyncTaskHandler("export-orders")     // value 优先，留空取 handler.name()
public class ExportOrdersHandler implements TaskHandler {
    @Override
    public String name() { return "export-orders"; }

    @Override
    public TaskResult execute(TaskContext ctx) {
        ctx.progress(10, "query");
        ctx.log("已开始");
        ctx.throwIfCancelled();        // 长循环里要检查
        return TaskResult.ok();
    }
}
```

同一名称重复注册**启动即失败**（不做后者覆盖前者的静默替换）。

## 3. 配置

```yaml
plugin:
  asynctask:
    enabled: true
    node-id: ""                # 留空按 spring.application.name 推导
    max-running: 16
    queue-capacity: 1024
    default-timeout-ms: 0      # 0 = 不限
    retain-completed: 1000
    store-type: mybatis        # mybatis（宿主有 MyBatis 时默认）/ memory
    push:
      sse: true                # /v2/asynctask/stream
      socket: true             # SocketSessionTemplate 广播
      event: "asynctask:progress"
```

## 4. 台账与重启恢复

- 建表脚本：`db/init/V1.0__init_all_asynctask.sql`（表 `sys_async_task`，由 FlywayLike 启动时创建；索引按 job 的 `V1.0__init_all_job.sql` 口径内联 `KEY`）
- 宿主持有 MyBatis 时默认落台账（`store-type: memory` 可关）；缺失 MyBatis 或台账装配失败时回落内存并 WARN，不拖垮启动
- **重启恢复**：`AsyncTaskRecoveryRunner` 在启动后把 `RUNNING` 收口为 `FAILED("节点重启，执行已中断")`，并把 `QUEUED`（含延迟未到点，按绝对 `planAt` 算剩余）按原 taskId / 链路重新入队；处理器未注册的记录（含全部脚本任务）跳过并告警，不阻塞启动
- 该链路（装配 + 真库台账 + 跨进程恢复）由 `temp/asynctask-persist-probe` 8/8 验证：首次运行落库、伪造遗留 RUNNING/QUEUED、二次启动收口与重投、恢复后新任务照常落库

## 5. 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/v2/asynctask/{taskId}` | 任务快照（`TaskSnapshot`：handler/state/attempt/costMs/error/result 等 JSON 友好字段） |
| GET | `/v2/asynctask/{taskId}/state` | 仅状态 |
| GET | `/v2/asynctask/trace/{taskTraceId}` | 按链路列出（含 next 派生任务，返回 `TaskSnapshot[]`） |
| GET | `/v2/asynctask/recent?limit=20` | 最近记录（`TaskSnapshot[]`，按创建时间倒序） |
| GET | `/v2/asynctask/handlers` | 已注册处理器 |
| GET | `/v2/asynctask/metrics` | 按处理器的耗时直方图与成功率 |
| GET | `/v2/asynctask/stats` | 引擎统计（受理/成功/失败/超时/取消/跳过/拒收/在跑/排队） |
| POST | `/v2/asynctask/submit` | 通用提交（`@Permission("admin")`）；`handler` 与 `scriptType`+`scriptSource` 二选一 |
| POST | `/v2/asynctask/{taskId}/cancel` | 请求取消 |
| GET | `/v2/asynctask/stream?taskId=&lastEventId=` | SSE：`snapshot` → 补发 `lastEventId` 之后 → 实时 `start/execute/progress/log` → `complete`，15s 一次 `ping` |
| GET | `/v2/asynctask/engines` | 脚本引擎清单（大写） |

### Lazy 聚合任务（`/v2/task/lazy/**`）

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/v2/task/lazy/plugins` | 已注册事件插件名（`barrier-gate` / `access-control` 等，来自 SPI） |
| GET | `/v2/task/lazy/converters` | 已注册数据转换器名（`map` / `json` / `bean` 等，来自 SPI） |
| GET | `/v2/task/lazy/tasks` | 当前内存中的 Lazy 任务列表（创建时间倒序） |
| POST | `/v2/task/lazy/tasks` | 创建任务（`@Permission("admin")`）：`taskId/plugin/converter/windowMillis/maxRecords/autoFlush` 均可选 |
| GET | `/v2/task/lazy/tasks/{taskId}` | 任务视图（统计、批次数、关闭态） |
| DELETE | `/v2/task/lazy/tasks/{taskId}` | 移除任务（未关闭先关闭，`@Permission("admin")`） |
| POST | `/v2/task/lazy/tasks/{taskId}/records` | 投递原始数据 `{data: 单条或数组}`（`@Permission("admin")`） |
| GET | `/v2/task/lazy/tasks/{taskId}/peek` | 惰性查看当前窗口记录（不清空窗口） |
| POST | `/v2/task/lazy/tasks/{taskId}/flush` | 输出当前窗口并清空（`@Permission("admin")`） |
| GET | `/v2/task/lazy/tasks/{taskId}/batches` | 保留的输出批次（最近批次优先） |
| POST | `/v2/task/lazy/tasks/{taskId}/close` | 关闭任务（幂等，保留供查看，`@Permission("admin")`） |
| POST | `/v2/task/lazy/aggregate` | 一次性聚合（不创建常驻任务），返回有序唯一记录 |

Lazy 聚合任务常驻内存（进程重启清空，不跨实例共享）；聚合规则（窗口去重、事件时间排序、插件规范化与转换器）全部委托 `utils-support-common-starter` 的 `TaskPortal` / `LazyTask`。

**提交入口按业务分流**：业务模块各自封装面向用户的提交（归属、参数校验、幂等键差异大）；这里的 `submit` 是给运维/控制台的通用入口，带管理员权限。

**脚本任务**：`{"scriptType":"groovy","scriptSource":"return [success:true]","param":"..."}`。引擎经公共 SPI 解析，宿主需引入对应引擎 starter（如 `utils-support-groovy-starter`）；`GET /v2/asynctask/handlers` 只列注册处理器，脚本引擎清单见 core 的 `ScriptTaskHandler.engines()`（**大写**）。

## 6. SSE 语义

- 首帧 `snapshot`：当前状态、attempt、进度、结果，前端不必等下一次进度
- **续传**：事件带 `id`（全局单调 seq），断线后重连带 `?lastEventId=<seq>`，服务端从环形缓冲补发该序号之后的帧（每任务保留最近 200 帧，超出窗口只补保留段）
- 终态后服务端主动结束流（带 `taskId` 时），避免连接泄漏
- 心跳 `ping` 防代理掐流

## 7. Socket 推送

`ObjectProvider<SocketSessionTemplate>` 延迟取用：宿主装了 socket-io / SSE 实现就广播 `asynctask:progress`，没装就静默跳过（轮询与 REST 不受影响）。**广播 + 前端按 taskId 过滤**，不做 userId→sessionId 定向（模块不持有会话归属映射）。

## 8. 与 job 的关系

`spring-support-job-starter` 依赖本模块：`@Job` 的执行可经 `JobTaskAdapter` 提交为异步任务，从而获得取消、进度与统一超时；`@Job` 方法、`JobHandler` Bean、治理 UI 均不变。多实例「同一周期任务只跑一次」仍由 job 的选主负责。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 5 处 ConditionalOnProperty） | 支持 | `plugin.asynctask.enabled`（`AsyncTaskAutoConfiguration` 类级，matchIfMissing）、`plugin.asynctask.push.sse`（SSE 控制器类级，同款 matchIfMissing）、`plugin.asynctask.store-type`（`mybatis` 分流）、`plugin.taskdistribution.enabled`（任务分发类级，matchIfMissing）、`plugin.taskdistribution.store-type`（memory/file/db 三分流，详见模块 README 开关表） |
| HTTP 端点 | 支持 | `/v2/asynctask/**`（人机，含 `/stream`）、`/v2/task/lazy/**`（Lazy 聚合任务与一次性聚合）与 `/v2/taskdistribution/**`（仅机器 4 端点：`task/submit`、`task/{id}/status`、`task/{id}/cancel`、`task/result`；人机管理端点与 `/stream` 已于 2026-12-18 退役） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `plugin.asynctask.enabled` | `@ConditionalOnProperty(prefix="plugin.asynctask", name="enabled", havingValue="true", matchIfMissing=true)`（`AsyncTaskAutoConfiguration` 类级） | 开启（不配置即装配异步任务底座） |
| `plugin.asynctask.push.sse` | `@ConditionalOnProperty(prefix="plugin.asynctask", name="push.sse", havingValue="true", matchIfMissing=true)`（`AsyncTaskSseController` 类级，另需 `SseEmitter` 类） | 开启（不配置即视为真） |
| `plugin.asynctask.store-type` | `@ConditionalOnProperty(prefix="plugin.asynctask", name="store-type", havingValue="mybatis", matchIfMissing=true)`（MyBatis 存储分流，未配置即走 mybatis 实现） | `mybatis`（缺省按 mybatis 装配） |
| `plugin.taskdistribution.enabled` | `@ConditionalOnProperty(prefix="plugin.taskdistribution", name="enabled", havingValue="true", matchIfMissing=true)`（`TaskDistributionAutoConfiguration` 类级） | 开启（不配置即装配任务分发） |
| `plugin.taskdistribution.store-type` | 按值三分流：`memory`（matchIfMissing，未配置即内存存储）、`file`、`db`（另需 MyBatis 类），均无其它缺省回退 | `memory`（不配置即内存存储） |

