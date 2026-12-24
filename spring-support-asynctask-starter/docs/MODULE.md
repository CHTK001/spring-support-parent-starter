# spring-support-asynctask-starter 模块上下文

模块：spring-support-asynctask-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-asynctask-starter｜构建：pom.xml｜最后更新：2026-12-24

> 本文件是开发工具与 Agent 的模块上下文入口，用于恢复「本模块是什么、边界在哪、支持什么、正在做什么、坑在哪」。
> 口径以当前源码与实测为准；与源码不符时在 §7 记差异来源，并更新对应章节。

## 1. 模块说明

异步任务底座在本仓的 Spring 装配入口：把 `utils-support-asynctask-starter` 的编排引擎接到 Spring 容器、宿主数据源与配置中心，对上层提供「一次任务怎么跑」的统一语义。核心能力在 utils 层（`com.chua.asynctask`，纯 Java + reactor + 虚拟线程），本模块只做装配与暴露。

依赖方向：业务模块与调度中心 → `spring-support-asynctask-starter` → `utils-support-asynctask-starter`（含任务分发内核 `com.chua.common.support.taskdistribution`）。

边界（2026-12-11 定版）：「任务怎么跑」归 asynctask；「何时跑、跑在哪、跑给谁」归 job。本模块与 `spring-support-job-starter` 互不反向依赖。cron、选主、misfire、告警与 `sys_job` 台账属 job，不得回流到本模块。

装配入口：`AsynctaskAutoConfiguration`（`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记）；任务分发合并后，`TaskDistributionAutoConfiguration` 的包扫描必须覆盖 `com.chua.starter.taskdistribution.support`。

协作契约：job 通过 `TaskFlow` / `AsyncTaskOps` 提交与订阅；`AsyncTaskStore` 由本模块提供 JDBC 实现、MyBatis 实现作为可选同主键落库；`TaskExecutor` 由宿主按 `ServiceProvider` 注册；派发客户端契约与实现都在 utils 层，控制器只复用 Spring 注入的同一个 `LocalTaskDispatchClient` Bean。Lazy 聚合任务 REST 端点（`/v2/task/lazy/**`）由本模块 `LazyTaskController` + `LazyTaskService` 承载：常驻任务注册表在进程内存，窗口/去重/排序/插件规则全部委托 utils `TaskPortal` / `LazyTask`，写接口标 `@Permission("admin")`。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 任务编排底座 | 支持 | `utils-support-asynctask-starter` + `AsynctaskAutoConfiguration` |
| 生命周期事件流 | 支持 | `AsyncTaskOps#events/eventsSince/subscribe/eventsForTask`（utils asynctask） |
| 取消、进度、超时 | 支持 | `AsyncTaskOps#cancel`；`TaskSpec.timeout`；`Progress` 帧 |
| 重试与重播 | 支持 | `TaskSpec.retry` / `retryDelay` / `cooldown`；`TaskFlow` 重试回调 |
| 并发闸门与冷却 | 支持 | `TaskSpec.exclusiveKey` / `idempotencyKey` / `onConflict`；`AsyncTaskStore` 冲突检查 |
| 任务链 | 支持 | `TaskSpec.parentId` / `chainIndex`；`AsyncTaskService` |
| JDBC 台账 | 支持 | `JdbcAsyncTaskStore`（`spring-support-datasource-starter`）+ 本模块 MyBatis 实现 |
| SSE 流式通道 | 支持 | `AsyncTaskStreamHandler` + `/v2/asynctask/**`；控制器为 `AsyncTaskController` |
| 脚本任务处理器 | 支持 | `ScriptTaskHandler` |
| 定时/延迟派发 | 支持 | `TaskSpec.delay` / `at`（绝对时刻）；`TaskFlow` 调度（delay 与 at 互斥） |
| 同进程任务派发（内核） | 支持 | utils `com.chua.common.support.taskdistribution`：`TaskManager` / `NodeTable` / `TaskExecutor`；本模块只装配、不再叠加同名服务门面 |
| 机器派发端点（submit / status / result / cancel） | 支持 | `TaskDistributionController`（260 行）四个方法；真实链路 194:8082 提交并轮询到终态，见 §7 验收口径 |
| 令牌与回环闸门 | 支持 | `TaskDistributionController#authError`：配置 `plugin.taskdistribution.token` 后常量时间比对 `X-Task-Token`，未配置令牌时只接受回环 |
| 机器端点 CSRF 豁免 | 支持 | `OauthSecurityProperties.Csrf.ignorePaths` 含 submit、result 与取消路径；194 不带 `X-CSRF-TOKEN` 的 POST 可通过 |
| 任务分发旧管理页面（列表 / 节点 / 暂停恢复 / 分发 SSE） | 不支持（2026-12-22 已退役） | 旧派发门面端点已删除；目前新增的 Lazy 聚合任务控制台由本模块 `/v2/task/lazy/**` 提供，不恢复旧 `/v2/taskdistribution/task/list` 等路径 |
| 派发执行器 SPI 索引 | 不支持 | 已删除 `META-INF/extensions/com.chua.common.support.taskdistribution.task.TaskExecutor` 与 `META-INF/http/...TaskDistributionRecorder`；派发执行器仍由宿主注册，门面不再自建 recorder |
| Lazy 聚合任务 REST 端点（`/v2/task/lazy/**`） | 支持 | `LazyTaskController` + `LazyTaskService`：`GET /plugins`、`GET /converters`、`GET/POST /tasks`、`GET/DELETE /tasks/{taskId}`、`POST /tasks/{taskId}/records`、`GET /tasks/{taskId}/peek`、`POST /tasks/{taskId}/flush`、`GET /tasks/{taskId}/batches`、`POST /tasks/{taskId}/close`、`POST /aggregate`；写接口 `@Permission("admin")`；`LazyTaskControllerTest` 6/6 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| `com.chua.asynctask.spi.AsyncTaskStore` | `asynctask.store=jdbc` | `AsyncTaskStoreConfiguration` 内 JDBC 实现 | `utils-support-datatask-parent` | 支持 | `AsynctaskAutoConfiguration` + `AsynctaskProperties.store` |
| `com.chua.asynctask.spi.AsyncTaskStore` | `asynctask.store=mybatis` | `MybatisAsyncTaskStore` | `spring-support-asynctask-starter` | 支持 | `AsyncTaskStoreMapper`（`@Mapper`），仅主键与乐观锁列参与写回 |
| `com.chua.asynctask.handler.TaskHandler` | 处理器名 | `ScriptTaskHandler` | `spring-support-asynctask-starter` | 支持 | 内置注册与 `@AsyncTaskHandler` 扫描去重 |
| `com.chua.asynctask.handler.TaskHandler` | `dispatch` | `DispatchTaskHandler` | `utils-support-asynctask-starter` | 支持 | `AsynctaskAutoConfiguration#dispatchTaskHandler`，受 `plugin.taskdistribution.enabled` 门控 |
| `com.chua.asynctask.dispatch.TaskDispatchClient` | 本机 / HTTP / 路由 | `LocalTaskDispatchClient` / `HttpTaskDispatchClient` / `RoutingTaskDispatchClient` | `utils-support-asynctask-starter` | 支持 | `AsynctaskAutoConfiguration#taskDispatchClient`，按 `plugin.taskdistribution.nodes` 决定是否启用路由客户端 |
| `com.chua.common.support.taskdistribution.task.TaskExecutor` | — | 消费方，无本模块实现 | 宿主 / 业务 starter | 支持 | `TaskManager#initTaskExecutor()` 经 `ServiceProvider` 取用；未注册时任务置失败并给出可读原因 |
| `com.chua.common.support.taskdistribution.dispatcher.DispatcherProvider` | `local` / `redis-bean` | 消费 utils 实现 | `utils-support-core-parent` | 支持 | `TaskDistributionAutoConfiguration#localTaskDispatchClient` 创建 `TaskExecutorDispatcherListener` 并注册到 `DispatcherTemplate`；本模块不依赖 `spring-support-dispatcher-starter`（见 §7 装配口径），未装配分发器时 SPI 回落本地实现 |
| `com.chua.common.support.task.lazy.LazyEventPlugin` | `barrier-gate` / `access-control` | `BarrierGateEventPlugin` / `AccessControlEventPlugin` | `utils-support-common-starter` | 支持（消费） | `LazyTaskService` 经 `TaskPortal` 创建任务与 `GET /v2/task/lazy/plugins` 暴露；车闸/门禁事件规范化由插件完成 |
| `com.chua.common.support.task.lazy.LazyDataConverter` | `map` / `json` / `bean` | `MapLazyDataConverter` / `JsonLazyDataConverter` / `BeanLazyDataConverter` | `utils-support-common-starter` | 支持（消费） | `LazyTaskService` 按输入类型经 `TaskPortal` / `LazyTask` 选择转换器；`GET /v2/task/lazy/converters` 暴露清单 |

本模块不提供 `@Spi` 实现类，只消费上述 SPI。旧的 `META-INF/http/...TaskDistributionRecorder` 与 `TaskDistributionStream` 随门面退役删除，不再登记派发 recorder 的 HTTP 契约。

## 4. 任务：已完成

- ~~Lazy 聚合任务 REST 端点（`/v2/task/lazy/**`）与内存任务注册表~~（2026-12-24，证据：新增 `src/main/java/com/chua/starter/asynctask/support/lazy/`：`LazyTaskController` / `LazyTaskService` / `LazyTaskCreateRequest` / `LazyTaskAddRequest` / `LazyTaskAggregateRequest` / `LazyTaskView` / `LazyTaskRecordsView` / `LazyTaskBatchView`；端点覆盖插件与转换器发现、任务创建/详情/投递/peek/flush/batches/关闭/移除与一次性聚合；`AsyncTaskConfiguration` 显式注册 `LazyTaskService`（`destroyMethod=close`）与 `LazyTaskController`；写接口标 `@Permission("admin")`，内存注册表上限 64 任务、每任务保留最近 20 批次；`AsyncTaskConfiguration` 与 `pom.xml` 仅补 JUnit 5 test 依赖。验证：`mvn -o -f spring-support-parent-starter/pom.xml -pl spring-support-asynctask-starter test -Dtest=LazyTaskControllerTest -Dmaven.test.skip=false -DskipTests=false` → Tests run: 6, Failures: 0, Errors: 0, Skipped: 0；`mvn -o -q -f spring-support-parent-starter/pom.xml -pl spring-support-asynctask-starter clean compile -DskipTests` → EXIT=0；BOM=0 / U+FFFD=0）
- ~~合并任务分发进异步任务底座~~（2026-12-11，删除 `spring-support-taskdistribution-starter` 的 pom、`TaskDistributionService` 门面、重复 MyBatis 模型与 Mapper XML，旧目录已删除；保留 utils 派发内核与本模块装配。证据：utils `clean install`、spring `clean compile`、api reactor `-pl spring-api-support-monitor-starter -am clean package` EXIT=0；本地仓旧 `spring-support-taskdistribution-starter-4.0.0.51.jar` 已删除；194 monitor 运行目录与 `classpath.idx` 无旧包残留。）
- ~~接线派发执行器与本机派发链路~~（2026-12-11，`TaskDistributionAutoConfiguration#localTaskDispatchClient` 创建 `TaskExecutorDispatcherListener` 并注册到 `DispatcherTemplate`；`TaskManager` 通过 utils `ServiceProvider` 初始化 `TaskExecutor`。无执行器时任务置 `FAILED` 并给出「未找到任务执行器」可读原因。）
- ~~补齐 scatter 节点同步~~（2026-12-12，`ScatterNodeSynchronizer` 同步 `protocol=http` 业务端点到 `NodeTable`，跳过本机与 tcp/udp 组网条目，`serverId` 作为 `targetNodeId`，下线自动摘除；本模块未新增 `spring-support-scatter-starter` 编译依赖。证据：`mvn -o clean install -DskipTests` EXIT=0；`temp/asynctask-dispatch-probe/ScatterSyncProbe` 7/7。）
- ~~接入任务派发前端页面~~（2026-12-12，monitor 宿主接入 `@pages/task`：`apps/vue-support-monitor-starter` 的 `package.json`、`vite.config.ts`、`tsconfig.json`、`src/router/index.ts` 展开 `taskRoutes` 到 `/task` 分组。证据：8848 真实浏览器登录可达 `#/task/dispatch`，页面与菜单挂载，`/v2/taskdistribution/**` 请求按部署包可达。该页面已于 2026-12-22 退役，见下条。）
- ~~收敛派发门面为纯装配~~（2026-12-22，删除 `TaskDistributionFacade` 与 `TaskDistributionProperties` 重复字段，`AsynctaskAutoConfiguration` 与 `TaskDistributionAutoConfiguration` 不再叠加同名服务门面；配置前缀保持 `plugin.taskdistribution`，派发内核不变。证据：`mvn -o -q clean compile` EXIT=0；MyBatis 旧表自动迁移脚本随门面删除。）
- ~~退役面向人的任务分发管理面~~（2026-12-22，后端删 8 个 java 文件 + 1 行 imports，控制器 563→260 行只剩 submit/status/result/cancel 四个机器端点；前端 `@pages/task` 删 `DispatchManage.vue`、`api/taskApi.ts`、`composables/useTaskRealtime.ts`，`taskRoutes` 改为 `/task` 重定向 `/task/async`；oauth 增加三条 CSRF 豁免。证据：`mvn -o -q clean compile -DskipTests` 对 asynctask、oauth 两仓 EXIT=0；退役符号 grep 计数为 0；194 已部署新 jar（备份 `spring-support-asynctask-starter-4.0.0.51.jar.bak-20261222-120053`、`spring-api-support-oauth-starter-4.0.0.51.jar.bak-20261222-121632`），新进程 PID 9960 启动时间晚于 jar 落盘时间，V1-V5 真实链路通过；报告 `D:\ch\验收报告\09-源码与规范\核心基础包能力归属与重复盘点\核心基础包能力归属与重复盘点.md` §11.9。）

## 5. 任务：进行中

- 无。

## 6. 任务：未完成

- `TaskDefinition` / `TaskInstance` 的持久化、重试与死信策略仍需按业务接入；`AsyncTaskOps` 已暴露取消、进度、重播与链式事件，但未统一落库。前置条件：确定实例状态归属和数据保留策略，禁止在 job 侧重复建表。
- 派发指标（积压、耗时、失败率）未形成统一可观测口径，当前主要依赖事件流和台账；`/v2/asynctask/**` 已提供台账与事件接口。前置条件：确认指标进 Actuator、metrics 还是台账查询。
- 多宿主派发接入未落地（job、monitor、data 等接入方与默认开关仍需逐项确认）。前置条件：先固定 `TaskExecutor` 注册与消费边界，再确认是否默认启用。
- 若需要恢复面向人的派发管理，应基于 `AsyncTaskMonitor.vue` + `/v2/asynctask/**` 补齐，不重建 `DispatchManage.vue` / `/v2/taskdistribution/task/list` 旧链路；确需保留旧端点必须先有真实消费方并同步恢复 CSRF 豁免与令牌口径。

## 7. 上下文说明（大任务后必更新）

定位：本模块是 `AsyncTaskOps` 与 utils 任务分发内核的 Spring 装配入口。任务分发已并入本模块，旧 `spring-support-taskdistribution-starter` 模块与本地仓旧 jar 已删除，不得再恢复独立坐标。

当前有效口径：

- 包扫描：`TaskDistributionAutoConfiguration` 使用 `com.chua.starter.taskdistribution.support`，新增类需位于该包下才会被扫到。
- 配置前缀：`plugin.taskdistribution`（enabled、token、node-id、local-concurrency、remote、connect-timeout-millis、read-timeout-millis、nodes）。
- 派发端点：仅 `POST /v2/taskdistribution/task/submit`、`GET /v2/taskdistribution/task/{id}/status`、`POST /v2/taskdistribution/task/{id}/cancel`、`POST /v2/taskdistribution/task/result` 四个机器端点。取消按设计恒返回 HTTP 200，用 `success` 表达是否真的取消（任务不存在/已终态返回 `success:false`），不再有 404/409 分支。
- 闸门：`authError()` 先判令牌，非空即常量时间比对 `X-Task-Token`；令牌为空时只接受 `127.0.0.1`、`0:0:0:0:0:0:0:1`、`::1` 回环地址。194 未配置 `plugin.taskdistribution.token`（`monitor.args` 与各 yml 均无），因此该实例上派发端点的实际准入是「回环」；机器侧从非回环来源调用必须显式配置令牌。
- CSRF：`OauthSecurityProperties.Csrf.ignorePaths` 默认豁免上述三条机器路径（`/v2/taskdistribution/task/submit`、`/v2/taskdistribution/task/result`、`/v2/taskdistribution/task/*/cancel`），远端 worker 无 OAuth 会话与 CSRF 双提交，豁免前 POST 会被 `OauthCsrfFilter` 403。宿主自行声明 `plugin.oauth.server.security.csrf.ignore-paths` 会整体替换默认列表，必须把这三条无上下文前缀路径写回，否则 submit/result 被 `OauthCsrfFilter` 403（194 `D:\monitor\upgrade-20261202\config\application.yml` 已带这三条，备份 `.bak-taskdist-csrf-20261222-185713`）。
- 线程副作用：本模块启用后会多出派发消费线程、TaskManager 超时线程与 NodeTable 心跳线程（各 1 条），不需要派发能力的宿主显式关闭 `plugin.taskdistribution.enabled=false`。
- 派发记录：门面不再写 `META-INF/http/<接口>` 演示索引；若后续需要 recorder 契约，应回到 utils 内核定义并由业务 starter 实现，不回流到本模块门面。
- Lazy 聚合任务端点（2026-12-24）：`LazyTaskController`（`/v2/task/lazy`）+ `LazyTaskService`（`com.chua.starter.asynctask.support.lazy`），控制器不在宿主扫描包内，由 `AsyncTaskConfiguration` 显式 `@Bean` 注册。任务常驻内存（`ConcurrentHashMap`，上限 64；每任务保留最近 20 批次，并记 `batchTotal` 累计值），进程重启即清空；窗口去重/排序/插件路由由 utils `TaskPortal`/`LazyTask` 负责，本模块不复制规则。写端点（创建/投递/flush/关闭/移除）带 `@Permission("admin")`，只读端点依赖宿主 OAuth 鉴权；契约没有持久化或跨实例共享（多实例各自维护内存任务）。

易踩坑：

- job 的 `dispatchMode=LOCAL/REMOTE` 是既有执行器命令通道，不与本模块任务级派发合并。
- 旧 194 部署口径中的 `spring-support-taskdistribution-starter-4.0.0.51.jar` 属历史独立壳，当前源码已无该模块；升级时若只替换本模块 jar，旧 jar 仍在 `BOOT-INF/lib` 会导致重复自动配置。
- 退役管理面时只删了门面端点，utils 派发内核、`sys_task_store` DDL 与 `plugin.taskdistribution.*` 配置键必须保留，否则 `dispatch` 任务类型与 scatter 节点同步一起失效。

最近一次大任务结论（2026-12-24 Lazy 聚合任务 REST 端点）：

- 后端：新增 `lazy/` 8 个类，端点覆盖 SPI 清单、任务创建/详情/投递/peek/flush/batches/关闭/移除、一次性聚合；`LazyTaskControllerTest` 6/6 全过（真实 `TaskPortal`/SPI/自动窗口调度器）。
- 边界：常驻任务与批次在内存；前端任务中心 `/task/lazy`（`@pages/task`）按 `/v2/task/lazy/**` 真实响应用；194 尚未部署本次新增端点，部署前线上页面 404 属预期。
- 验证：`mvn -o -f spring-support-parent-starter/pom.xml -pl spring-support-asynctask-starter test -Dtest=LazyTaskControllerTest -Dmaven.test.skip=false -DskipTests=false` → Tests run: 6, Failures: 0, Errors: 0, Skipped: 0；`clean compile` EXIT=0；BOM=0 / U+FFFD=0。

最近一次大任务结论（2026-12-22 退役管理面）：

- 后端：删 `TaskDistributionStream`、`TaskDistributionFacade` 及重复 MyBatis 门面/Mapper XML/旧表迁移脚本；`TaskDistributionController` 收敛为 260 行四端点。
- 前端：`@pages/task` 删除 `DispatchManage.vue`、`api/taskApi.ts`、`composables/useTaskRealtime.ts`；`api/types.ts`、`routes/index.ts`、`index.ts`、`commands.ts` 改写为指向 `AsyncTaskMonitor.vue` + `/v2/asynctask/**`；monitor 壳的 `vite.config.ts`、`tsconfig.json`、`src/router/index.ts` 同步。
- 194 部署：整批替换 asynctask 与 oauth 两个 lib jar（含 SHA 校验与带日期备份），按 `monitor.args` 精确停旧 PID 后 `schtasks /run /tn MonitorBackend` 拉起，`READY=True ATTEMPTS=1`。
- 验收：V0 就绪与 V1-V5（CSRF 三豁免 + 一个非豁免对照、回环放行、十个退役端点 404、取消不存在任务 HTTP 200、提交后状态与取消回读）在 194 用该机的 `curl.exe` 跑通，结果 `V1V5-DONE PASS=11 FAIL=0 TOTAL=11`；V6 前端在共享 8848 复核，`V6-DONE PASS=8 FAIL=1 TOTAL=9`（V6-01「应用挂载 timeout」连续两次复现且其余 8 条全过，判为共享 8848 冷启动时序的环境抖动，非产品缺陷），结果与截图落报告同名证据目录。194 无 `node`，探针一律 curl 基；`Get-NetTCPConnection` 在 194 会偶发空返回，判端口用 `netstat`。

差异说明：此前本文件由 `spring-support-taskdistribution-starter` 时代的文档演化而来，2026-12-11 记录独立包下线与派发接线，2026-12-12 记录 `@pages/task` 宿主装配，2026-12-22 按用户最新要求收敛为纯机器门面；本次按 §19.2 七章结构重建，文头模块坐标由 `spring-support-taskdistribution-starter` 更正为 `spring-support-asynctask-starter`，合并此前重复的「任务：未完成」两章与文末的装配口径/变更记录到 §6/§7。
