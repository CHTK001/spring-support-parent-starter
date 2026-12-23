模块：spring-support-job-powerjob-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-job-powerjob-starter｜构建：pom.xml｜最后更新：2026-12-22

## 1. 模块说明

PowerJob 调度引擎实现：把基座 `JobEngine` 契约翻译成 PowerJob OpenAPI 调用。宿主引入本 starter 并设 `plugin.job.engine=powerjob` 即选中；缺省 `local` 时本模块不装配任何 Bean。任务定义事实源仍是基座 `sys_job` 台账；本模块不读库不写库，PowerJob 侧只保存任务副本与调度状态，经 `jobName = jobKey` 映射。

依赖方向：本模块 → `spring-support-job-starter`（契约）→ common；不依赖任何 API 仓模块，基座也不依赖本模块（引不引由宿主决定）。装配入口 `META-INF/spring/...AutoConfiguration.imports` → `PowerJobEngineAutoConfiguration`。

与基座协作的口径：`plugin.job.engine=powerjob` 时基座关闭本地 LeaderLoop / 执行器 / 重复派发（SINGLE 组 4 个 Bean 加了 `engine=local` 条件）；引擎装配与配置不一致时基座启动校验直接失败，不静默回落。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 任务登记/更新（按 jobKey 幂等 upsert） | 支持 | `PowerJobEngineAdapter#declare`，`jobNameEq` 回查 + `saveJob` |
| 调度配置修改（CRON/FIXED/DELAY/NONE） | 支持 | `#updateSchedule`，映射 `TimeExpressionType` |
| 启停任务 | 支持 | `#changeStatus` → `enableJob/disableJob` |
| 立即触发 | 支持 | `#trigger` → `runJob(id)` |
| 删除任务 | 支持 | `#remove` → `deleteJob` |
| 单任务运行态读取 | 支持 | `#runtime` → `fetchJob` |
| 按分组/关键字列出运行态 | 支持 | `#list` → `queryJob`（`tagEq`/`jobNameLike` 下推） |
| 运行态分页 | 支持 | `#page`：服务端过滤 + 本地切片（`JobInfoQuery` 无分页） |
| 任务类型过滤（SCHEDULED 默认调度 / DISPATCH 手动派发） | 支持 | `#page` 按 `JobRuntimeVO.taskTypeOf` 同口径过滤：`NONE` 且停用才算 DISPATCH |
| `@Job` 注解任务同步到外部引擎 | 支持 | 基座 `JobAnnotationScanner#afterSingletonsInstantiated` 经 `engine.declare` 同步，缺失分组继承 `plugin.job.cluster.group` |
| 广播 / MAP / MAP_REDUCE 执行模式 | 不支持 | 能力位只声明 STANDALONE；其余模式需引擎侧执行上下文，未接 |
| 工作流 DAG | 不支持 | `workflow=false`，未接 `saveWorkflow` |
| Worker 治理 / 在线日志 | 不支持 | 只读 OpenAPI 未覆盖，`workerManagement/onlineLog=false` |
| 实例停止/重试 | 不支持 | 契约无实例级方法；`instanceStop/instanceRetry` 位为 true 供 UI 侧后续扩展 |
| 连接真实 PowerJob Server 的端到端验收 | 未实测 | 本地无 PowerJob Server；`src/acceptance` 已有两层夹具：模拟层 47/47 PASS，真实层未提供 `-Dpj.address` 时 SKIP，命令见 `src/acceptance/README.md` |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| JobEngine | powerjob | PowerJobEngineAdapter | spring-support-job-powerjob-starter | 支持 | Spring Bean 装配（`@ConditionalOnProperty engine=powerjob`），非 ServiceProvider 索引 |
| （消费）JobEngine 契约 | — | — | spring-support-job-starter | 支持 | 源码 `implements JobEngine`，依赖 job-starter |

本模块不使用 `ServiceProvider` SPI 索引：引擎选择是 Spring 装配期决策（`plugin.job.engine` 门控），按 `@ConditionalOnProperty` 装配即达意；写索引反而会绕过条件评估。

## 4. 任务：已完成

- ~~PowerJob 引擎适配器（10 方法 + 映射表）~~（2026-12-22，证据：`mvn -o -q -pl spring-support-job-powerjob-starter compile -DskipTests` EXIT=0）
- ~~根 POM 登记 module 与 dependencyManagement（powerjob-client / fastjson 兼容层单源）~~（2026-12-22，证据：`mvn -o validate` 通过，编译 EXIT=0）

## 5. 任务：进行中

（无）

## 6. 任务：未完成

- 真实 PowerJob Server 端到端验收：本地无 Server 实例，`src/acceptance/PowerJobAdapterLiveTest` 就绪（需 `-Dpj.address`/`-Dpj.app`/`-Dpj.password`），未连真实例跑过（2026-12-23）；无 Server 时跑 `PowerJobAdapterMockServerTest`（47/47 PASS，真实 HTTP 往返 + 真实客户端反序列化，覆盖协议映射与 fastjson 兼容层；不覆盖真实鉴权/Worker 执行闭环）。
- 广播 / MAP / MAP_REDUCE 模式：PowerJob 侧支持但需 Worker 端执行上下文（BasicProcessor 之外的 Processor 类型），当前只登记 STANDALONE（2026-12-22）。
- Worker 治理与在线日志 UI：`workerManagement/onlineLog` 能力位为 false，待 OpenAPI 侧接入后再开（2026-12-22）。

## 7. 上下文说明（大任务后必更新）

- 连接参数开箱默认值（2026-12-23）：`address-list=[127.0.0.1:7700]`、`password=123456`（PowerJob 内置应用默认密码，生产必须覆盖）、`appName` 取 `spring.application.name`（**不是 `server.name`**）后再回落 `powerjob-agent-test`；`https://` 地址自动选 `Protocol.HTTPS`。
- NTP 任务口径（2026-12-23）：基座不再提供 `TimeSyncJob`，由 API 仓 `common-server` 的 `server.ntp.sync`（`ServerNtpJobConfiguration`，前缀 `plugin.server.support.ntp`）登记，避免双入口；`@Job` 注解任务经 `JobAnnotationScanner` 同步到外部引擎，分组统一取 `plugin.job.cluster.group`。
- 映射口径定版：`jobKey→jobName`（幂等 upsert，`JobInfoQuery.setJobNameEq` 回查）、`group→tag`、`CRON→CRON`、`FIXED→FIXED_RATE`、`DELAY→FIXED_DELAY`、`NONE→API+enable=false`、`executeType 恒 STANDALONE`、`processorType 恒 EXTERNAL`（`processorInfo=jobKey`）、`SKIP→maxInstanceNum=1` / `ALLOW→配置值`、`executeTimeout 秒→instanceTimeLimit 毫秒`、`failRetry→instanceRetryNum`。
- 依赖定版：`powerjob-client 5.1.7` 排除 `com.alibaba:fastjson:1.2.84`，显式引 `com.alibaba:fastjson:2.0.66`（fastjson2 官方兼容层，全 API 覆盖）；okhttp/guava/commons-io/jackson 由根 POM 管理；kryo 不引（仅 Worker 侧）。不引 `powerjob-worker`（绑 Spring 5.3.31，与宿主 Boot 4.1.2 冲突）。
- `ResultDTO` 无 `getCode`（只有 `isSuccess/getData/getMessage`）；`JobInfoDTO` 枚举字段是 Integer；`JobInfoQuery` 无分页（`list` 全量 + 本地切片）；`InstancePageQuery` 的 `totalItems` 是 long——本版未用实例分页（契约无实例级方法）。
- **`addressList` 必须是 `host:port`**：`ClusterRequestServiceOkHttp3Impl` 用 `String.format("%s://%s%s%s", protocol, address, "/openApi", path)` 自行拼 URL，写 `http://127.0.0.1:7700` 会拼成 `http://http://127.0.0.1:7700/openApi/...` → `UnknownHostException: 不知道这样的主机 (http)`。`PowerJobProperties#normalizedAddresses()` 已剥 scheme 与尾斜杠（2026-12-23 真实 HTTP 探针首次踩到）。
- `jobSingle*` 4 个 Bean 的 `engine=local` 条件在基座 `JobAutoConfiguration`，不在本模块；两个 `@ConditionalOnProperty` 叠加（role + engine）是合法写法。
- 任务类型过滤（SCHEDULED 默认调度 / DISPATCH 手动派发） | 支持 | `#page` 按 `JobRuntimeVO.taskTypeOf` 同口径过滤：`NONE` 且停用才算 DISPATCH
- `@Job` 注解任务同步 | 支持 | 基座 `JobAnnotationScanner` 在外部引擎时经 `engine.declare` 同步，缺失分组继承 `plugin.job.cluster.group`
- NTP 时钟同步 | 不支持 | 由 API 仓 `common-server` 的 `server.ntp.sync`（`ServerNtpJobConfiguration`）登记，基座不再重复提供 `TimeSyncJob`
