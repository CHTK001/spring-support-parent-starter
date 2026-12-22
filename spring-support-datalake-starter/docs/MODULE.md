模块：spring-support-datalake-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-datalake-starter｜构建：pom.xml｜最后更新：2026-12-22

## 1. 模块说明

- 一句话定位：数据中台管理装配：服务端 + `/v2/datalake/**` 管理面，管线配置可落库（`DatalakeManageAutoConfiguration` javadoc）。
- 依赖方向：上游宿主 `DataSource`（JDBC 管线管理器发现条件 `L34-35`）与 `datalake.enabled=true` 开关；下游：开启后宿主获得服务端与管理端点。
- 边界：归属本模块的是管理装配；管线引擎/Sink 实现归 utils 层 `datalake` SPI（经 `ServiceLookup` 发现），不归属采集业务（见 R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `DatalakeManageAutoConfiguration`（单行，实测）；排在数据源自动配置之后（`@AutoConfigureAfter` 三数据源配置）。
- 协作契约（与相邻模块）：控制器条件统一 `@ConditionalOnProperty(datalake.enabled=true)` 而非 `@ConditionalOnBean(DatalakeServer)`（类注释记录 Boot4 下后者恒不命中致整组 404 的实证）；容器关闭时同步停服务端（`SmartLifecycle`）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty，8 Bean 复用） | 支持 | `datalake.enabled`（八 Bean 级，无 `plugin.` 前缀、无 matchIfMissing，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/datalake,/stream |
| AI 处理段客户端绑定（`AiStageChatClientBinder`） | 支持 | 受 `datalake.enabled=true` 门控；启动从 `ChatClient` Bean 绑定 `AiStageClients`、关闭解绑；未装配时不启动失败，`/v2/datalake/stages` 报 `available=false`，`*-ai` 段 fail-closed |
| 回溯 Sink 接管与引擎注入（`history` 别名冲突） | 支持 | `DatalakeManageAutoConfiguration#datalakeTravelSinkWiring`：对 `TravelHistorySink` 注入 `TimeRawEngine`；若 SPI 命中旧 delta `HistorySink`，经 `SinkManager#register(DataSink)` 用 `TravelHistorySink` 覆盖；200.200 启动日志与真实 PostgreSQL CDC 链路已验 |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-datalake-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~编排四段 AI 处理段的宿主绑定（`ChatClient` Bean → `AiStageClients`；`/stages` 增 `available`）~~（2026-12-18，证据：新增 `AiStageChatClientBinder` + `@Bean aiStageChatClientBinder`；`DatalakeManageController#stages` 增加 `available` 字段；`mvn -o -pl spring-support-datalake-starter clean compile` BUILD SUCCESS；AI 段实现与门户测试在 utils `utils-support-datalake-sink-starter`（`StageProcessorTest` 10/10））
- ~~修复 `history` Sink 别名冲突：数据湖宿主主动用 `TravelHistorySink` 覆盖旧 delta `HistorySink` 并注入 `TimeRawEngine`~~（2026-12-22，证据：`utils-support-datalake-starter` 新增 `SinkManager#register(DataSink)`，`DatalakeManageAutoConfiguration#datalakeTravelSinkWiring` 检测未注册 Travel 实现时覆盖；200.200 启动日志 `已用 TravelHistorySink 覆盖同名 history Sink`、`[travel] 回溯 Sink 启动, engine=jdbc`；真实 PostgreSQL CDC 落 7 条 `db-change`，24 项校验通过）
- ~~历史层改接时间回溯（删除 DeltaHistoryStore 接线，事件留痕/订阅回放读 travel，`/v2/delta-history/**` 兼容端点迁到 `spring-support-travel-starter`）~~（2026-12-17，证据：`DlServiceRuntime#recordHistory` 写 `TimeRawRecord`；`DlServiceController#replaySubscriber` 读 travel；`spring-support-datalake-starter` 与 `spring-support-travel-starter` `mvn -o -q compile` 均 EXIT=0；datalake 回归测试 5/5）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`DatalakeManageAutoConfiguration` 源码与 imports 单行实测；`temp/module-quality-report.txt`）
- ~~订阅区间回放与主动计数口径核对（后端 `replay(from,to)` 已具备参数；服务层已聚合 `received/delivered/eventTotal`）~~（2026-12-14，证据：`DlServiceController#replaySubscriber`、`DlServiceRuntime#snapshot`；前端区间弹窗已接）
- ~~socket 实时推送双通道与数据源迁 192.168.200.200~~（2026-12-15，证据：`DlServiceController#broadcast` 单点双投 SSE+Socket，`POST /sse/connect` 实测两帧 `datalake/services`；200.200 `datalake-mysql` 六表与源库逐表对账 1/1/30/1/9/26，194 切换后 `overview maxSeq=35 total=35`；门户测试 datalake 5/5、delta 5/5）
- ~~历史三口径分页端点与导出模式收窄~~（2026-12-15，证据：`DeltaHistoryController` 新增 `as-of-seq/{seq}/page`、`as-of-time/page`，`/export` 支持 `mode=seq|time|range`；18196 实测 total 35/9、导出 4/10 行，探针 `temp/dl-socket-accept/enhance-accept.mjs` 15/15）
- ~~模块六页浏览器页面级真点（总览/数据历史/服务管理/服务配置/编排管理/订阅管理）~~（2026-12-15，证据：验收报告《数据湖四页面验收》§8.9 P1–P16；总览 8 项 KPI 与 `/v2/datalake/metrics` 一致（服务 1、其余 0）、服务卡标「已停止」与 `enabled=false` 一致；历史三口径 total 3/9/35 与 `as-of-seq`/`as-of-time`/`range-page` 逐项一致并含翻页与导出 toast；服务管理筛选写入加密 URL `?keyword=enc1~…`、无命中空态；服务配置页渲染运行态与采集器（下拉可枚举 KCP/EIP）；编排管理导入/导出/行内操作在位；订阅管理空态与新建弹窗取消零写入。截图 `20b`/`21`/`22`/`23b`/`24`/`26`/`27`/`28`/`29`/`30`/`32`/`33`/`34`/`35`/`36`/`38`/`39`/`40`）
- ~~宿主链路两处启动阻断修复（部署侧）~~（2026-12-15，证据：旧 `utils-support-spring-starter` 仍注册已删除的 `ScriptProviderSpringRegistrar` 导致 monitor 启动 `ClassNotFoundException: ScriptProviderResolver`，用当前构建替换后 8082 监听；并发会话补齐 `utils-support-common-starter` 的 `Sm4Cipher` 后 `POST /v2/user/login` 回 `00000`。备份 `utils-support-spring-starter-4.0.0.51.jar.bak-scriptresolver-20261215-2115`，两端 SHA256 `BA142F2A…F874C`）

## 5. 任务：进行中

- （无）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 历史/时间旅行已归 `spring-support-travel-starter`：本模块不再装配 `DeltaHistoryStore`；`history` Sink 由 travel 的 `TravelHistorySink` 实现并在服务端构建后注入引擎；`/v2/delta-history/**` 由 travel 模块提供兼容读（读 `kind=datalake-event` 记录）。数据湖部署 lib 同时保留旧 `utils-support-delta-lake-starter`（旧历史页兼容读仍用它）时，其 `HistorySink` 与 `TravelHistorySink` 同注册为 `history`；`datalakeTravelSinkWiring` 必须优先注入 Travel 实现，缺失时通过 `SinkManager#register` 覆盖注册，避免 SPI 顺序让旧实现吞掉 CDC 写入（2026-12-22 200.200 实测）。
- `jdbc-diff` 捕获实现 `DataSourceAwareCapture`：宿主把已装配的 DataSource 注入，避免「重复填连接串/口令」和「填 127.0.0.1 指错主机」导致启动成功却零事件；`TravelCaptureService` 启动捕获时自动注入。

- 关键类/入口：`DatalakeManageAutoConfiguration`（imports 单行；8 处 `@ConditionalOnProperty(datalake.enabled=true)` 同条件）、`DatalakeManageController`（`/v2/datalake/**`）、`DlServiceController`/`DlServiceRuntime`（服务实例运行时，§4/§5 已有区间回放与计数结论）。
- 当前有效口径：未开 `datalake.enabled` 时管理面与服务端整体不装配；宿主已有自定义 `PipelineManager` 时不补默认 JDBC 管理器（`@ConditionalOnMissingBean`）。**本模块不监听任何端口**——`DatalakeServer` 是进程内管线/采集器/订阅器容器，HTTP 服务端在独立部署壳 `spring-api-support-datalake-starter`（194:18196）。**开关缺省关闭的真实副作用**：① `DatalakeServer.start()` 启动采集器/订阅器与位点写入；② `DlServiceController` 构造期注册 `scheduleAtFixedRate(broadcast, 2, 2, SECONDS)`（L125）的 2 秒 SSE 广播。因此宿主必须显式确认再开，不是纯粹「少写一行配置」的问题。
- 易踩坑：类注释已定案——控制器条件不得改回 `@ConditionalOnBean(DatalakeServer)`，Boot4 下跨自动配置类按已登记 Bean 判定恒假，端点整组 404 且无报错；新控制器必须跟同一属性条件。**AI 段的客户端不在本模块注入**：`*-ai` 是 utils 的 SPI 实现，只能经 `AiStageClients` 静态绑定；`AiStageChatClientBinder` 按「`ChatClient` Bean → `ChatClientCatalog#getDefault()`」取（与 `ReleaseAiConfiguration` 同口径，AI 模块的 `ChatClientRegistry` 就是默认来源），**不要改成按 SPI 名 `getExtension`**——`ChatClient` 的实现（workbuddy/magpie/free-channel/openai）构造器都要 `ChatClientSetting`，无参取不到。两种来源都缺失时 `available=false` 且管线引用即 fail-closed，**不要**在控制器里兜造客户端或用 `TextChatService` 偷偷适配。
- 最近一次大任务结论：2026-12-15 socket 双通道（SSE `/stream` 与 Socket `POST /sse/connect` 同快照双投，信封 `{module:"datalake",event:"services",data,timestamp}`）与数据源迁往 192.168.200.200 MariaDB 11 已落地并部署 194:18196；部署壳必须带 `utils-support-mysql-starter`（Engine SPI），历史引擎对 MariaDB 产品名走 mysql 兜底。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
