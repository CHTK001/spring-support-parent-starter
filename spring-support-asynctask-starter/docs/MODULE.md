模块：spring-support-asynctask-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-asynctask-starter｜构建：pom.xml｜最后更新：2026-12-19

## 1. 模块说明

- 一句话定位：异步任务装配与任务分发端点：asynctask 主装配 + taskdistribution 分发配置（双域同模块，见 §2 端点行）。
- 依赖方向：上游以本模块四组自动配置为准（见装配入口）；下游：宿主按开关装配后获得 `/v2/asynctask` 与 `/v2/taskdistribution` 端点组。
- 边界：归属本模块的是任务执行装配与分发端点；存储 DDL 在本模块 `db/init/V1.0__init_all_asynctask.sql`，不归属业务规则本身（见 R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 5 类（实测）：`AsyncTaskAutoConfiguration`、`AsyncTaskBridgeConfiguration`、`AsyncTaskConfiguration`、`AsyncTaskMybatisConfiguration`、`TaskDistributionAutoConfiguration`。
- 协作契约（与相邻模块）：分发域独立开关 `plugin.taskdistribution.enabled`（缺省 true）与存储类型 `store-type`（file/db 分支）；asynctask 域开关经 `AsyncTaskProperties.PRE`（enabled/push.sse/store-type）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 5 处 ConditionalOnProperty） | 支持 | `plugin.asynctask.enabled`（类级，matchIfMissing）、`plugin.asynctask.push.sse`（同款 matchIfMissing）、`plugin.asynctask.store-type`（mybatis 分流，matchIfMissing）、`plugin.taskdistribution.enabled`（类级，matchIfMissing）、`plugin.taskdistribution.store-type`（memory/file/db 分流，详见模块 README 开关表） |
| HTTP 端点 | 支持 | `/v2/asynctask/**`（人机，含 `/stream`）与 `/v2/taskdistribution/**`（仅机器 4 端点：`task/submit`、`task/{id}/status`、`task/{id}/cancel`、`task/result`） |
| 节点类型（DISPATCH / EXECUTE / BOTH） | 支持 | `plugin.taskdistribution.type` 与 `nodes[].type`；`NodeTable.matchByTags` 只选可执行节点；缺省 BOTH；`/meta` 返回本机 `nodeType`、`/node/list` 每行返回 `nodeType`（`TaskDistributionContextProbe` 14/14） |
| 执行结果写回（执行端 → 派发节点） | 支持 | `POST /v2/taskdistribution/task/result`（令牌/回环闸门，幂等）；`ResultJournal`+`ResultWriteBack` 退避重试；探针 11/11（写回链路）与 9/9（自派发端到端） |
| 在途持久化（待接受 → 处理中 → 完成即清） | 支持 | 远端提交建影子任务 PENDING→RUNNING 落 `TaskStore`；写回收口后 `handleResult` 终态并 `store.removeTask`；`PersistRecoveryProbe` 8/8 仍过 |
| 任务分发人机管理端点 | 不支持（2026-12-18 已退役） | 退役前曾有（历史对照，均已删除）： `GET /task/list`（`createdAt` 倒序）、`GET /task/{id}`（含 `task/status/result/history`）、`POST /task/{id}/cancel`、`DELETE /task/{id}`、`GET /node/list`、`DELETE /node/{id}`、`GET /meta`（执行器类型 + 令牌标记 + 本机节点/`nodeType`）、`POST /task/create`、`GET|POST /stream`（SSE：连接即推 `task-changed` 触发首屏刷新，状态变化推 `task-changed`/`task-completed`，20s 注释帧保活）（路由客户端派发）；均 `@Permission(role={"SUPER_ADMIN","ADMIN"})`，浏览器轮 49/49 实测（该人机管理面已于 2026-12-18 退役，见 §7）
| 任务分发机器端点（远端工作节点协议） | 支持 | 仅 4 个：`POST /task/submit`（回 `taskId`+`PENDING`）、`GET /task/{id}/status`（回 `status`+`result`）、`POST /task/{id}/cancel`（回 `success`）、`POST /task/result`（幂等收口，回 `applied`）；鉴权走 `plugin.taskdistribution.token`（`X-Task-Token`）或本机回环，**不加 `@Permission`**；2026-12-19 起三个 POST 路径默认进 `OauthSecurityProperties.Csrf.ignorePaths` |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-asynctask-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~任务分发人机管理面退役（后端侧）+ 机器端点保留~~（2026-12-19，证据：`TaskDistributionController` 重写为 563→约 250 行、只留 submit/status/cancel/result 四端点并统一走 `authError` 令牌/回环闸门；删除 `stream/TaskDistributionStream.java`；`TaskDistributionAutoConfiguration` 去掉 stream Bean 与控制器构造参数；`OauthSecurityProperties.Csrf.ignorePaths` 追加三个机器 POST 路径（API 仓）；`mvn -o -q compile -pl spring-support-asynctask-starter` EXIT=0、`mvn -o -q compile -pl spring-api-support-oauth-starter` EXIT=0；调用面实测 194 `boot.log` 12-15~12-18：被删端点仅来自旧页面、pause/resume/删除/踢节点零调用；`utils-support-asynctask-starter` 与 `HttpTaskDispatchClient` 的 4 条路径零改动）

- ~~查询端点返回 `TaskSnapshot`（原返回 `Task`，非 getter 访问器导致 Jackson 序列化为空对象）~~（2026-12-17，证据：`AsyncTaskController` detail/trace/recent 改返回快照并补 `toSnapshot`；`mvn -o -q -pl spring-support-asynctask-starter compile` EXIT=0；README 端点表同步并删掉不存在的 `/stored` 行）
- ~~控制器装配修复：`AsyncTaskController`/`AsyncTaskSseController` 是 `@RestController` 但不在宿主扫描包，模块内从未注册 → `/v2/asynctask/**` 全 404（194 实测 `S0503C0000`）~~（2026-12-17，证据：`AsyncTaskConfiguration` 补两个 `@Bean`（SSE 带 `push.sse` + Servlet Web + `SseEmitter` 门控）；`mvn -o -q -pl spring-support-asynctask-starter compile` EXIT=0）
- ~~194 部署后 `/v2/asynctask/**` 真实端点验收（stats/recent/handlers/metrics 全 200，前端 24/24）~~（2026-12-17，证据：`D:\ch\验收报告\02-监控\异步任务监控\异步任务监控.md`；部署对 `spring-support-asynctask-starter` 85712B/`8539E1C1…` + `utils-support-asynctask-starter` 101632B/`0C45A925…` 同批，**只换 Spring 侧会 `NoSuchMethodError: TaskExecutorDispatcherListener.<init>` 起不来**；统计与 recent 为进程内存口径，重启清零）
- ~~异步任务监控页逐控件生产级验收（54/54，51 张断言截图）~~（2026-12-18，证据：`D:\ch\验收报告\02-监控\异步任务监控\` 同名 md + 51 张截图 + `results.json`；探针 `temp/asy-accept/fast.mjs`）
- ~~Docker 双实例部署验收：远端派发链路打通，修两处真实缺陷（派发客户端 UA 被判爬虫 403、状态查询仅 ADMIN 导致远端拿不到结果）~~（2026-12-18，证据：utils `9e284f332`（`HttpTaskDispatchClient` 补 `User-Agent` + 改用 `/task/{id}/status`）、spring `9d3fc5ded`（`TaskDistributionController` 新增令牌鉴权的机器状态入口）；实测 `workerNodeId=asy-b`、`data=demo:250@asy-b`，对端停机时远端派发直接失败不回落本机；报告 `D:\ch\验收报告\07-平台能力\任务分发多实例部署验收\任务分发多实例部署验收.md`，架构口径见 `docs/taskdistribution-architecture.md` §9）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：imports 5 行与双域配置类源码实测；`temp/module-quality-report.txt`）
- ~~任务派发页同进程复跑收口（29/31，业务全过）~~（2026-12-14，证据：`D:\ch\验收报告\02-监控\任务派发页生产级验收\任务派发页生产级验收.md` 同进程复跑收口节 + 同目录 `04-detail-drawer.png`/`10-deleted.png`/`result.json`，种子 `monitor-1797251844665-2`）
- ~~任务派发页筛选/关键词/暗色补测（34/35，业务全过）~~（2026-12-14，证据：同报告筛选/关键词/暗色补测节 + `04-filter-failed.png`/`05-keyword-empty.png`/`12-dark.png`/`13-deleted.png`/`result.json`，种子 `monitor-1797256843877-3`）
- ~~路径穿透全量误杀修复后复跑（34/35，业务全过）~~（2026-12-15，证据：同报告 2026-12-15 节 + 提交 `45e4f85c5`、热补备份 `*.bak-pathtraversal-20261214-234901`，种子 `monitor-1797264015027-1`）
- ~~任务派发页干净进程全过复跑（34/34）~~（2026-12-15，证据：同报告干净进程全过复跑节 + `result.json` 34/34，种子 `monitor-1797291687201-1`）
- ~~任务派发页测试复跑（34/35，业务全过）~~（2026-12-15，证据：同报告测试复跑节 + `result.json` 34/35，种子 `monitor-1797295694463-3`）
- ~~任务派发页增强配套：`POST /v2/taskdistribution/task/create` 与 `GET /v2/taskdistribution/meta` 落地，列表按 `createdAt` 倒序~~（2026-12-15，证据：提交 `ba0e5a3b4`；`mvn -o -pl spring-support-asynctask-starter compile` EXIT=0；浏览器轮 49/49 中 `api-create-ok`/`create-row-visible` 判定；报告「功能增强轮」节）
- ~~`/task/create` 返回 `ResponseEntity` 绕过统一响应信封的修复~~（2026-12-15，证据：改为 `Map` 返回后响应体为 `{"code":"00000","data":{"success":true,"taskId":…}}`（`result.json` 的 `BODY /task/create`）；194 单类热补备份 `*.bak-taskcreate-20261215-232122`、条目 57→57、class SHA `640041E6…` 双端一致，拉起后 `8082 /ms/server/host` 200）

- ~~节点类型 + 结果写回 + 在途持久化（执行端写回、派发端收口即清）~~（2026-12-16，证据：`temp/task-writeback-probe/WriteBackProbe` 11/11、`SelfDispatchProbe` 9/9、`TwoContextProbe` 15/15（双上下文跨节点写回 + 派发端掉线落流水 + 重开保留 + 恢复补写并删流水）；三条链路回归 job `JobE2eProbe` 6/6、派发 `TaskDistributionContextProbe` 12/12、直接 `ContextProbe` 8/8；持久化 `PersistRecoveryProbe` 8/8；utils 与 spring 均 `mvn -o compile` EXIT=0）
- ~~任务派发实时推送（SSE `/v2/taskdistribution/stream`）~~（2026-12-17，证据：`TaskDistributionStream` 注册 `TaskStateListener`，状态变更推 `task-changed`/`task-completed`（载荷只带 taskId/status/at），连接即推一帧触发首屏刷新，20s 注释帧保活，断连自动摘除；控制器 `/stream` 支持 GET/POST 且 `@Permission`；`mvn -o compile` EXIT=0；**已随 194 发版并实测** `GET|POST /v2/taskdistribution/stream` → `200 text/event-stream`、`/task/{id}` 返回 `history`、`/task/submit`+`DELETE` 走通；前端订阅需双通道，见 `pages/task` 提交 `89b337ce6`）
- ~~任务详情状态时间线（`/task/{id}` 返回 `history`）~~（2026-12-17，证据：`TaskManager.TaskHolder` 记录 `status`+`at`（`addTask` 记 PENDING、`updateStatus` 变更时追加），控制器 `getTask` 输出 `history`；`mvn -o compile` EXIT=0；**浏览器断言待稳定窗口补**（当前 194 重启/共享 8848 易主））
- ~~194 发版（节点类型 / 写回端点 / 早到结果缓冲）~~（2026-12-17，证据：`D:\monitor\upgrade-20261202\lib` 三 jar 备份 `*.bak-td-20261217-*` 后替换；看门狗 MaintenanceOn → 精确停 8082 → `schtasks /Run /TN MonitorBackend` → host 200；`POST /task/result` 回环+Bearer 返回 `{success:true,applied:false}`；jar 内含 `NodeType`/`ResultWriteBack`；报告「4.1 194 部署」；数据源仍为本机 3306/6379，未切 200.200）
- ~~两 JVM 跨进程验收 + 修复「结果早于任务登记」竞态~~（2026-12-17，证据：`temp/task-writeback-probe/TwoJvmProbe` 15/15（强杀派发端 JVM → 结果落文件流水 → 重启后补写并删流水）；`TaskManager` 早到结果缓冲（上限 1024，`addTask` 补投）；回归 `TaskDistributionContextProbe` 14/14、`ContextProbe` 8/8、`PersistRecoveryProbe` 8/8；提交 `ca6dacb0c`）

## 5. 任务：进行中

- 无。

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`AsyncTaskAutoConfiguration`（`enabled` 缺省 true）、`AsyncTaskSseController`（`push.sse`，imports 外的端点类）、`TaskDistributionAutoConfiguration`（`plugin.taskdistribution.enabled` 缺省 true，`store-type` file/db 二选一装配）、`AsyncTaskProperties`/`TaskDistributionProperties`（双配置绑定）。
- 当前有效口径：两域开关独立，任一域关掉不影响另一域；`store-type=mybatis` 走 MyBatis 装配（`AsyncTaskMybatisConfiguration`），缺省按注解 `matchIfMissing` 口径（见各配置类）。
- 易踩坑：imports 共 5 行，漏任何一行对应子域静默不装配（Boot 对 imports 缺类只过滤不报错）；分发域配置类在 `taskdistribution.support.configuration` 包，扫包时勿按 asynctask 包名漏检。
- 口径（2026-12-16 定版）：**任务只有两种**——标准任务（本进程执行）与派发任务（提交到工作端执行）；`dispatch`、`script:<engine>`、job handler 都只是实现/用法，不是第三种任务类型。派发任务的 `taskType` 只是「选哪个执行器实现」的键。
- 口径（2026-12-16 定版）：**结果写回主路径是执行端推送**，`GET /task/{id}` 轮询仅作兼容与人工查询。跨机写回必须配 `plugin.taskdistribution.source-url`（执行端据此回写），否则退回轮询。
- 易踩坑（2026-12-16 实证）：**影子任务与执行任务同 id**——同机自派发时两者落在同一 `TaskManager`，`registerShadow` 已按「已存在则跳过」处理；跨进程时派发侧只有影子任务，靠 `/task/result` 收口。
- 易踩坑（2026-12-16 实证）：**完成即清的只是「在途持久化」**——`TaskManager.handleResult` 终态 `store.removeTask`，重启恢复只针对 PENDING/RUNNING；任务列表（内存台账）仍保留到手动删除/重启。
- 易踩坑（2026-12-16 实证）：`TaskDispatchRequest` 新增 `sourceNodeId/sourceUrl` 两个组件后，旧的 11/12 参构造器保留为兼容重载；新增调用点请用 `builder(...).sourceUrl(...)`，不要按参数位置硬填。
- 口径（2026-12-16 定版）：**任务批量取消/删除不设后端批量端点**——前端逐条调用既有单任务端点并汇总成功/失败数（`pages/task` 的 `handleBatch`）。不要为此新增 `/batch` 接口；若将来需要事务性批量（全成全败或统一回滚），再按新契约单独评估。
- 易踩坑（2026-12-15 实证）：**管理端控制器不要返回 `ResponseEntity`**——`ApiUniformResponseBodyAdvice` 对 `ResponseEntity` 原样透传，不套 `{code,data}` 信封，前端按信封读 `res.data` 会恒空；同控制器统一返回 `Map`/`List`，业务失败用 `success:false` + `message`。`submitTask` 例外（机器入口，需要真实 403/400 状态码）。
- 最近一次大任务结论：2026-12-15 任务派发页功能增强配套（新建派发 + 元信息 + 列表倒序）已入库（`ba0e5a3b4`）并经浏览器 49/49 复验；`/task/create` 信封缺陷修复后已单类热补 194（备份 `*.bak-taskcreate-20261215-232122`）。
- 口径（2026-12-19 定版）：**`/v2/taskdistribution/**` 只剩机器协作面**——`task/submit`、`task/{id}/status`、`task/{id}/cancel`、`task/result`。四个端点都没有 OAuth 用户身份，鉴权只认 `plugin.taskdistribution.token`（`X-Task-Token`，常量时间比较）或本机回环；它们的三个 POST 路径已默认进 CSRF 豁免（`OauthSecurityProperties.Csrf.ignorePaths`）。`HttpTaskDispatchClient` 硬编码的 4 条路径必须继续存在，改路径等于同时升级所有在线工作节点。人机管理面（列表/详情/新建/暂停/恢复/删除/节点/元信息/SSE）与前端 `/task/dispatch` 页面已于 2026-12-18 退役，人类侧改用 `/v2/asynctask/**`；不要再往这条前缀下加浏览器端点，否则要为它单独评估 CSRF 与鉴权。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
