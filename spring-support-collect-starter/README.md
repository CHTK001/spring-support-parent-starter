# spring-support-collect-starter

采集调度一体化平台：可视化流程编排 + 复用调度平台作业台账，覆盖「数据源 / 目录 / 字段 / 变量 / 函数 → 流程与版本 → 任务执行 / 结果 / 告警通知」的完整采集链路。在 spring-support 体系中，它是被业务系统依赖后即整体生效的业务 starter；定时排期随本模块提供（依赖 `spring-support-job-starter`，`plugin.job.enable=false` 时回落本地兜底），「AI 生成流程」经 HTTP 调用 `spring-support-ai-starter`，不是 Maven 依赖。Maven 坐标 `com.chua:spring-support-collect-starter:4.0.0.51`；运行基线父 POM `spring-boot-starter-parent:4.1.2`（Spring Boot 4.1.2，Java 25）；自动装配登记于 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（无 `spring.factories`，Boot 4 已移除旧机制）。

## 1. 架构图

```mermaid
flowchart TB
    APP["宿主应用（任意 Spring Boot 4 / Jakarta 应用，如 spring-api-support-*）"]

    subgraph COLLECT["spring-support-collect-starter"]
        direction TB
        CFG["自动装配层：CollectAutoConfiguration（@ComponentScan + @MapperScan）<br/>CollectScheduleConfiguration ｜ StaticResourceMimeConfiguration"]
        CTRL["接入层：14 个 @RestController（/v2/collect/**）"]
        SVC["核心服务层：CollectFlowService / CollectExecutionService /<br/>CollectDesignerService / CollectNoticeService 等 14 个实现"]
        ENG["执行引擎：CollectEngine（令牌语义执行）+ CollectExecutorRegistry<br/>+ 23 个 CollectShapeExecutor（engine.executor）"]
        SPI["SPI 层：CollectShapeExecutor / CollectFunctionProvider / CollectFlowProvider<br/>CollectNotifyChannel / CollectFlowSchedulePort / CollectSink / CollectDedupStore"]
        DAL["数据层：13 个 Mapper + 实体（collect_* 表）<br/>CollectDatabaseSink（每任务一实例）/ CollectRecordDedupStore"]
        CFG --> CTRL --> SVC
        SVC --> ENG
        SVC --> DAL
        ENG --> SPI
        ENG --> DAL
    end

    subgraph BASE["依赖的基础设施模块"]
        MYB["spring-support-mybatis-starter ｜ spring-support-datasource-starter"]
        DH["spring-support-datapool-starter（数据源台账 datasource_info）"]
        CS["spring-api-support-common-system-starter（消息中心 SysMessageService）"]
        CR["utils-support-crawler-starter / utils-support-common-starter"]
        GR["utils-support-groovy-starter + groovy（ScriptProvider 的 groovy 实现）"]
    end

    JOB["spring-support-job-starter（sys_job 台账与派发）"]
    AI["spring-support-ai-starter（仅 HTTP 调用，非 Maven 依赖）"]

    APP -->|"加依赖即生效"| COLLECT
    COLLECT --> BASE
    COLLECT -->|"sys_job 排期"| JOB
    COLLECT -.->|"plugin.collect.ai.base-url"| AI
```

## 2. 核心流程图

一次流程执行的请求处理 / 数据流转：

```mermaid
flowchart TB
    U["POST /v2/collect/execution/run<br/>body = CollectRunDTO(collectFlowId, variables, persist)"] --> CT["CollectExecutionController.run"]
    CT --> ES["CollectExecutionServiceImpl.runFlow"]
    ES --> FS["CollectFlowService.requireFlow + readDsl<br/>（取 collect_flow.collect_flow_dsl）"]
    ES -->|"占用流程并发名额 reserve()"| TK["创建 collect_task 任务行"]
    ES -->|"虚拟线程 launcher（newThreadPerTaskExecutor）"| EN["CollectEngine.run：令牌语义遍历流程图<br/>（loopCount 展开 / loopParallel 入池 / 边上 condition 与异常流向）"]
    EN --> RG["CollectExecutorRegistry.get(shape)"]
    RG --> EX["CollectShapeExecutor.execute(node, context, variables)<br/>（request / link / extract / sql / script / process …）"]
    EX --> VAR["出参写回 variables：outputVariable → data / dataJson，<br/>下游以 ${'$'}{data}、${'$'}{rows}、${'$'}{节点id.字段} 引用"]
    EN --> SK["CollectSink = CollectDatabaseSink"]
    SK --> DB[("collect_task_log 节点日志即时写<br/>collect_record 结果批量落<br/>collect_task 计量按阈值回写")]
    EN -->|"任务终态"| CH["CollectNoticeService 模板渲染 + 命中判断 → CollectNotifyChannel：email / webhook / station"]
    CH --> DB2[("collect_notice 留痕；station 落 sys_message")]
```

## 3. 能力清单

| 能力域 | 关键类 | 入口 / 触发方式 |
| --- | --- | --- |
| 自动装配 | `CollectAutoConfiguration`、`CollectScheduleConfiguration`、`StaticResourceMimeConfiguration` | `AutoConfiguration.imports` + 组件扫描；开关 `plugin.collect.enable` |
| 流程设计与版本 | `CollectFlowServiceImpl`、`CollectFlowVersionServiceImpl` | `POST /v2/collect/flow/save`、`PUT /v2/collect/flow/status`、`POST /v2/collect/flow-version/save`、`POST /v2/collect/flow-version/rollback` |
| 设计器支撑 | `CollectDesignerServiceImpl`、`CollectAgentCatalog` | `GET /v2/collect/designer/metas`、`GET /v2/collect/designer/runtime`、`POST /v2/collect/designer/ai-generate` |
| 流程执行 | `CollectExecutionServiceImpl`、`CollectEngine`、`CollectExecutorRegistry`、`CollectDatabaseSink` | `POST /v2/collect/execution/run`、`POST /v2/collect/execution/dry-run`、`POST /v2/collect/execution/stop` |
| 节点执行器（23 种） | `CollectRequestExecutor`、`CollectExtractExecutor`、`CollectSqlExecutor`、`CollectScriptExecutor`、`CollectProcessExecutor` 等 | 经 `CollectShapeExecutor` SPI 注册；设计器 `GET /v2/collect/designer/metas` 展示工具箱 |
| 数据源管理 | `CollectDatasourceServiceImpl`、`CollectDatasourceRegistry`（读 datapool 台账） | `GET /v2/collect/datasource/options`、`POST /v2/collect/datasource/test`、`GET /v2/collect/datasource/tables` |
| 变量与函数 | `CollectVariableServiceImpl`、`CollectFunctionServiceImpl`（兼 `CollectFunctionProvider`）、`CollectFunctionRegistry` | `POST /v2/collect/variable/save`、`POST /v2/collect/function/save`、`POST /v2/collect/function/test` |
| 任务与结果观测 | `CollectTaskServiceImpl`、`CollectRecordServiceImpl`、`CollectFieldServiceImpl`、`CollectRecordDedupStore` | `GET /v2/collect/task/page`、`GET /v2/collect/task/logs`、`GET /v2/collect/task/quality`、`GET /v2/collect/record/page` |
| 通知与告警 | `CollectNoticeServiceImpl`、`CollectNotifyChannel` 三个实现、`CollectAlertRuleServiceImpl` | `GET /v2/collect/notice/channels`、`POST /v2/collect/notice/test`、`POST /v2/collect/alert-rule/toggle` |
| 运行参数 | `CollectSettingsServiceImpl`（表 `collect_setting` 为唯一可信来源） | `GET /v2/collect/settings/list`、`PUT /v2/collect/settings`、`POST /v2/collect/settings/reset` |
| 定时排期 | 本模块内 `CollectFlowSchedulePort` / `JobFlowSchedulePort`（sys_job 台账）/ `CollectFlowJobHandler` / `CollectSelfCheckJob`，job 关闭时回落 `LocalOnlyFlowSchedulePort` | `PUT /v2/collect/flow/status`；定时到点由调度引擎派发 |
| 建表与种子数据 | `db/init/V2.1__init_all_api_collect.sql`（13 张 `collect_*` 表）、`db/init/V2.0__initdata_all_api_collect.sql` | 由 `plugin.datasource.script` 以 `classpath*:db/init/*.sql` 扫描执行（ONCE 语义：空库才建） |

内置节点类型（23 种，shape → 执行器）：来源 `start` / `request` / `link` / `extract` / `sql` / `neo4j-read` / `influxdb-read` / `entry`；加工 `filter` / `dedup` / `exists` / `script` / `ai` / `agent` / `process`；控制 `condition` / `sleep` / `comment`；输出 `database` / `neo4j-write` / `influxdb-write` / `output` / `end`。

## 4. Bean 能力矩阵

> 除显式 `@Bean` 外，其余 Bean 均来自 `CollectAutoConfiguration` 的 `@ComponentScan("com.chua.starter.collect")`，Bean 名默认为类名首字母小写。同名覆盖需 `spring.main.allow-bean-definition-overriding=true`。

| Bean 名 | 类型 | 装配条件（含默认值） | 可否覆盖 | 典型用途 |
| --- | --- | --- | --- | --- |
| `collectFlowSchedulePort` | 中立 `CollectFlowSchedulePort` | 排期适配在 job 核心之后、采集兜底之前注册；job 关闭时提供 `LocalOnlyFlowSchedulePort` | 用户提供同类型 Bean 即优先，无需开启同名覆盖 | 构造器注入接口；换调度器不改流程 |
| `yamlMimeMappings` | `WebServerFactoryCustomizer<TomcatServletWebServerFactory>`（`StaticResourceMimeConfiguration`） | 随组件扫描装配（即 `plugin.collect.enable=true`，缺省 true） | 可再注册自己的 `WebServerFactoryCustomizer`，勿同名 | 为 SPA 的 `.yaml/.yml` 补 `text/yaml` MIME 映射 |
| `collectProperties` | `CollectProperties`（`plugin.collect.*`） | `@EnableConfigurationProperties(CollectProperties.class)`，随自动装配生效 | 改 yml 即可，无需覆盖 Bean | 读取采集平台全部运行参数 |
| `collectEngine` | `CollectEngine` | `plugin.collect.enable=true` | 不建议覆盖（任务编排核心） | 流程图执行、超时与并发控制 |
| `collectExecutorRegistry` | `CollectExecutorRegistry` | `plugin.collect.enable=true`；构造期先初始化运行参数，再收集执行器 | 不建议覆盖；扩展走 `CollectShapeExecutor` | `get(shape)` / `metas()` / `shapes()` |
| `collectFunctionRegistry` | `CollectFunctionRegistry`（实现 `CollectBuiltinInvoker.UserHook`） | `plugin.collect.enable=true`；`function.enable=false` 时仅不挂函数解析链，Bean 仍注册 | 不建议覆盖 | 函数解析缓存，`invalidate()` 立即刷新 |
| `collectDatasourceRegistry` | `CollectDatasourceRegistry` | `plugin.collect.enable=true` | 不建议覆盖 | 把数据源引用解析成可建池参数 |
| `collectRecordDedupStore` | `CollectRecordDedupStore`（实现 `CollectDedupStore`） | `plugin.collect.enable=true` | 可自实现 `CollectDedupStore` 并 `@Primary` | 结果判重（基于 `collect_record`） |
| 23 个节点执行器 | 各 `Collect*Executor`（实现 `CollectShapeExecutor`） | 随扫描装配（`plugin.collect.enable=true`）；另：`script` → `plugin.collect.script.enable`、`process` → `plugin.collect.process.enable`、`ai` → `plugin.collect.ai.enable` + `@ConditionalOnClass(AiChatFacadeService)`、`agent` → `plugin.collect.agent.enable` + `@ConditionalOnClass(AgentRegistry)` | 新 shape 自由扩展；同 shape 重复注册先到者生效、后到者忽略并告警 | 各节点类型的实际执行逻辑 |
| 14 个 Service 实现 | `CollectFlowServiceImpl` 等 | `plugin.collect.enable=true`；`collectFunctionServiceImpl` 另要求 `plugin.collect.function.enable=true` | 可注入；替换需同名覆盖或 `@Primary` | 按接口注入（如 `CollectFlowService`） |
| 14 个 Controller | `CollectFlowController` 等 | 每个类均有 `@ConditionalOnProperty plugin.collect.enable`（缺省 true） | 一般不注入（HTTP 入口） | REST API |
| `collectEmailNotifyChannel` / `collectWebhookNotifyChannel` | `CollectNotifyChannel` | `plugin.collect.notify.enable=true`；email 未配 `spring.mail.host` 时仍注册，发送返回可读失败原因 | 可扩展新渠道；同 `channel()` 先注册生效（Spring 侧优先于 `@Spi`） | 任务终态通知投递 |
| `collectStationNotifyChannel` | `CollectNotifyChannel` | `plugin.collect.notify.enable=true` **且** `@ConditionalOnBean(SysMessageService.class)` | 同上 | 站内消息（容器无消息中心时自动不注册） |
| `collectJobEmailAlarmNotifier` / `collectJobWebhookAlarmNotifier` | `JobAlarmNotifier` | 随采集模块装配；采集开启且存在 `JobOperator` | 可追加自己的告警实现 | job 告警转 email/webhook 渠道 |
| `collectSelfCheckJob` | `@Job("collect.self.check")` 本地自检任务 | 随采集模块装配；cron `0 0/30 * * * ?`，分组 `collect-flow` | 不建议覆盖 | 由调度引擎登记 |
| （非 Bean）`CollectDatabaseSink` | `CollectSink` 的数据库实现 | **不是 Spring Bean**：每次执行由 `CollectExecutionServiceImpl` 按任务创建 | — | 要换落库行为时实现 `CollectSink`（见第 8 节） |

## 5. 完整配置

### 5.1 `plugin.collect.*`（`CollectProperties`，前缀常量 `CollectProperties.PRE = "plugin.collect"`）

| 配置路径 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `plugin.collect.enable` | `boolean` | `true` | 平台总开关，关闭后不装配控制器、服务、执行引擎与调度任务 |
| `plugin.collect.default-thread-count` | `int` | `4` | 流程默认并行线程数，可被流程定义覆盖 |
| `plugin.collect.max-concurrent-tasks` | `int` | `16` | 单实例在途任务上限，手动、定时、草稿共享，包含准备与收尾；满额立即拒绝，不在内存中无限排队。设置接口范围 1–1024，调低不取消已接收任务 |
| `plugin.collect.request-timeout-ms` | `int` | `30000` | 单次抓取默认超时毫秒，节点未显式配置时使用 |
| `plugin.collect.request-retry-times` | `int` | `1` | 默认重试次数，节点未显式配置时使用 |
| `plugin.collect.user-agent` | `String` | Chrome/120 的 Mozilla UA（`DEFAULT_USER_AGENT`） | 默认 User-Agent，节点未显式配置时使用 |
| `plugin.collect.sql-allow-write` | `boolean` | `false` | SQL 节点是否允许写语句（非 SELECT/WITH/SHOW）；默认禁止，写库改走 `database` 节点（PreparedStatement 绑定） |
| `plugin.collect.task-timeout-ms` | `long` | `1800000`（30 分钟） | 单任务最长执行毫秒，超时置失败并中断流程线程池；量级保护由 `max-record-per-task` 兜底 |
| `plugin.collect.max-record-per-task` | `int` | `100000` | 单任务最多落库记录数，超出丢弃并写任务日志 |
| `plugin.collect.preview-length` | `int` | `500` | 节点出参预览保留字符数 |
| `plugin.collect.node-output-limit` | `int` | `2000` | 各节点产出留存条数上限（`${'$'}{nodes.<id>.字段}` 的底表）；0 或负数不限 |
| `plugin.collect.exists-batch-size` | `int` | `500` | 「查已存在」节点 IN 查询每片条数，避免超 `max_allowed_packet` |
| `plugin.collect.script.enable` | `boolean` | `true` | 脚本节点开关；关闭后执行器不注册，存量流程校验报「类型未注册」 |
| `plugin.collect.function.enable` | `boolean` | `true` | 自定义函数库开关；关闭后自定义函数不再进解析链，`${'$'}{}` 与脚本里的 `fn` 只剩内置函数，`CollectFunctionServiceImpl` 也不再装配。注意函数管理接口（`CollectFunctionController`）只带 `plugin.collect.enable` 条件、强依赖该服务实现，所以关闭前需一并处理该接口的装配，否则启动失败 |
| `plugin.collect.notify.enable` | `boolean` | `true` | 执行通知开关；关闭后任务终态不投递，试发直接失败并给原因 |
| `plugin.collect.process.enable` | `boolean` | `true` | 子流程节点开关；关闭后子流程执行器不注册 |
| `plugin.collect.process.max-depth` | `int` | `5` | 子流程嵌套层数上限，超过后节点直接失败 |
| `plugin.collect.ai.enable` | `boolean` | `true` | 「AI 生成流程」开关（还要求类路径有 `AiChatFacadeService`） |
| `plugin.collect.ai.base-url` | `String` | `http://127.0.0.1:8787` | ai-starter 服务地址（默认与采集后端同机，走回环） |
| `plugin.collect.ai.model` | `String` | `deepseek-v4.1-flash` | 模型名，须为 ai-starter 中已启用的模型 |
| `plugin.collect.ai.trust-header` | `String` | `x-nomi-local-trust` | 本地信任头名（ai-starter `LocalTrustAuthFilter` 约定） |
| `plugin.collect.ai.trust-value` | `String` | `collect-designer` | 本地信任头的值（服务端只要求非空） |
| `plugin.collect.ai.timeout-ms` | `int` | `180000` | 单次生成总超时毫秒（整图 JSON 生成较慢） |
| `plugin.collect.agent.enable` | `boolean` | `true`（未配置即开启） | Agent 节点开关（`CollectProperties.Agent`）。`CollectAgentExecutor` 以 `@ConditionalOnProperty` 读取（`matchIfMissing=true`），并要求类路径存在 `com.chua.starter.ai.support.registry.AgentRegistry`，缺类时自动不注册 |
| `plugin.collect.agent.timeout-ms` | `long` | `120000` | Agent 调用兜底超时毫秒，节点 `callTimeoutMs` 留空时使用；`0` 表示不限制。超时只中断等待并按失败策略处置，不保证底层 Agent 立即停止 |
| `plugin.collect.agent.failure-strategy` | `String` | `fail` | Agent 调用失败默认策略：`fail` 中断流程 / `skip` 记警告后跳过 / `defaultValue` 写入兜底值继续；节点参数优先于本配置 |
| `plugin.collect.persistence.type` | `String` | `database` | 内置结果持久化实现：`database` 数据库落库 / `none` 只跑流程不落结果；经 `CollectSinkFactory` 选择，宿主替换工厂 Bean 后本项不再参与选择 |
| `plugin.collect.persistence.search-enabled` | `boolean` | `true` | 是否维护 `collect_record` 的 Lucene 全文索引；关闭后 `GET /v2/collect/record/search` 降级为数据库 LIKE 模糊查询 |
| `plugin.collect.persistence.search-index-path` | `String` | 空（回落 `java.io.tmpdir/collect-search-index`） | Lucene 索引目录；索引可经 `POST /v2/collect/record/search/rebuild` 从结果表全量重建，生产建议显式指向稳定盘 |

### 5.2 相关联动配置（非本模块前缀，但直接影响本模块）

| 配置路径 | 归属 | 说明 |
| --- | --- | --- |
| `plugin.datasource.script` | spring-support-datasource-starter | 建表脚本执行开关；本模块 `classpath*:db/init/*.sql`（13 张 `collect_*` 表 + 种子数据）由它扫描执行，ONCE 语义 |
| `plugin.job.enable` 等 | spring-support-job-starter | job-starter 自己的开关；为 `false` 时本模块排期自动落到 `LocalOnlyFlowSchedulePort` 兜底 |
| `spring.mail.host` 等 | Spring Boot 邮件自动配置 | 未配置时 `CollectEmailNotifyChannel` 仍在渠道列表，但发送返回「未配置邮件账号」的可读失败原因 |

> 运行期可用 `GET /v2/collect/settings/list` 读取全部参数定义（类型、范围、缺省值、是否重启生效），`PUT /v2/collect/settings` 在线修改（写 `collect_setting` 表立即生效），`POST /v2/collect/settings/reset` 恢复 yml 缺省。

### 5.3 逐项配置示例（按功能分组）

> 全部键都属于 `plugin.collect.*`（`CollectProperties`），注释即「含义 + 默认值」。YAML 一律空格缩进。

#### ① 总开关与执行引擎

控制平台是否装配、流程并发与抓取默认行为。

```yaml
plugin:
  collect:
    enable: true               # 平台总开关，默认 true；false 时控制器/服务/引擎/调度全部不装配
    default-thread-count: 4    # 流程默认并行线程数，默认 4；流程未配置或 ≤0 时回落此值
    request-timeout-ms: 30000  # 单次抓取默认超时毫秒，默认 30000；节点超时留空或 ≤0 时回落此值
    request-retry-times: 1     # 默认重试次数，默认 1；节点配置为负时执行侧钳到 0
    user-agent: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"  # 默认 UA
```

#### ② SQL 与结果保护

SQL 节点安全边界与任务级失控保护。

```yaml
plugin:
  collect:
    sql-allow-write: false      # SQL 节点是否允许写语句，默认 false；写库走 database 节点
    task-timeout-ms: 1800000    # 单任务最长执行毫秒，默认 1800000（30 分钟）
    max-record-per-task: 100000 # 单任务最多落库记录数，默认 100000，超出丢弃并写任务日志
    preview-length: 500         # 节点出参预览字符数，默认 500（执行侧最小按 32 生效）
    node-output-limit: 2000     # 节点产出留存条数上限，默认 2000；0 或负数不限
    exists-batch-size: 500      # 「查已存在」IN 查询每片条数，默认 500（执行侧最小按 1 生效）
```

#### ③ 脚本 / 函数 / 子流程

节点类型级开关：关闭后对应执行器不注册，存量流程校验报「类型未注册」。

```yaml
plugin:
  collect:
    script:
      enable: true             # 脚本节点开关，默认 true
    function:
      enable: true             # 自定义函数库开关，默认 true；关闭后 ${'$'}{} 与脚本只剩内置函数
    process:
      enable: true             # 子流程节点开关，默认 true
      max-depth: 5             # 子流程嵌套层数上限，默认 5；配置 ≤0 时按 1 层生效
```

> 注意：`function.enable=false` 时 `CollectFunctionServiceImpl` 不再装配，而函数管理接口（`CollectFunctionController`）强依赖该服务实现，关闭前需一并处理该接口的装配，否则启动失败。

#### ④ 执行通知

```yaml
plugin:
  collect:
    notify:
      enable: true             # 执行通知开关，默认 true；false 时任务终态不投递，试发直接失败
```

#### ⑤ AI 生成流程

设计器「AI 生成」把自然语言描述发给 ai-starter（OpenAI 兼容接口）产出流程 DSL。

```yaml
plugin:
  collect:
    ai:
      enable: true                      # 开关，默认 true；还要求类路径有 AiChatFacadeService
      base-url: http://127.0.0.1:8787   # ai-starter 地址，默认本机回环（同机部署）
      model: deepseek-v4.1-flash        # 模型名，须为 ai-starter 已启用模型
      trust-header: x-nomi-local-trust  # 本地信任头名
      trust-value: collect-designer     # 本地信任头的值（服务端只要求非空）
      timeout-ms: 180000                # 单次生成总超时毫秒，默认 180000
```

#### ⑥ Agent 节点

```yaml
plugin:
  collect:
    agent:
      enable: true             # Agent 节点开关，默认 true（未配置即开启）；还要求类路径有 AgentRegistry
      timeout-ms: 120000       # Agent 调用兜底超时毫秒，默认 120000；0 表示不限制
      failure-strategy: fail   # 失败默认策略：fail / skip / defaultValue，节点参数优先
```

#### ⑦ 结果持久化

```yaml
plugin:
  collect:
    persistence:
      type: database           # 内置实现：database=数据库落库 / none=只跑流程不落结果
      search-enabled: true     # collect_record 的 Lucene 全文索引开关，默认 true
      search-index-path: ""    # 索引目录；留空用 java.io.tmpdir/collect-search-index
```

## 6. 使用方式

### 6.1 Maven 坐标

```xml
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-collect-starter</artifactId>
    <version>4.0.0.51</version>
</dependency>
```

### 6.2 最小启用示例

启动类不需要任何额外注解——组件扫描（`@ComponentScan("com.chua.starter.collect")`）与 Mapper 扫描（`@MapperScan("com.chua.starter.collect.mapper")`）已内置。常量 `CollectAutoConfiguration.BASE_PACKAGE` / `MAPPER_PACKAGE` 可供消费方自行控制扫描范围。

```java
@SpringBootApplication
public class CollectApp {
    public static void main(String[] args) {
        SpringApplication.run(CollectApp.class, args);
    }
}
```

```yaml
plugin:
  collect:
    enable: true            # 总开关，默认 true
    sql-allow-write: false  # SQL 节点默认只读
    notify:
      enable: true
# 数据源与建表脚本遵循 spring-support-datasource-starter / datapool 约定；pom 已自带 h2（runtime）可免外部库启动，生产换 MySQL 按数据源中心登记。
```

保存并运行一个最小流程（`start → request → output`，DSL 契约见 `CollectFlowSaveDTO` / `CollectDslDTO` / `CollectNodeDTO` / `CollectEdgeDTO` / `CollectParamDTO`）：

```bash
curl -X POST http://localhost:8080/v2/collect/flow/save -H 'Content-Type: application/json' -d '{
  "collectFlowName": "示例-抓取一个页面",
  "dsl": {
    "name": "示例-抓取一个页面",
    "nodes": [
      {"id": "n1", "shape": "start",   "name": "开始", "params": []},
      {"id": "n2", "shape": "request", "name": "抓取", "params": [
          {"name": "url", "value": "https://example.com", "description": ""}]},
      {"id": "n3", "shape": "output",  "name": "输出", "params": []}
    ],
    "edges": [
      {"id": "e1", "from": "n1", "to": "n2"},
      {"id": "e2", "from": "n2", "to": "n3"}
    ]
  }
}'

# 运行（persist=false 只试跑不落结果；true 写入 collect_record），再查任务与节点日志
curl -X POST http://localhost:8080/v2/collect/execution/run -H 'Content-Type: application/json' -d '{"collectFlowId": 1, "variables": [], "persist": false}'
curl 'http://localhost:8080/v2/collect/task/page?current=1&size=10'
```

### 6.3 核心依赖与运行前提

| 依赖 | 是否可选 | 引入 / 不引入的效果 |
| --- | --- | --- |
| `spring-support-job-starter` | 必带（排期台账） | 流程登记进 `sys_job`、cron 派发与任务告警；job 关闭时排期回落本地兜底，定时能力明确提示未开放 |
| `spring-support-mail-starter` | 必带（告警通道） | 提供 `spring.mail.*` 自动配置与 SMTP 实现；未配置账号时邮件告警通道返回可读错误 |
| 数据库驱动 | 部署壳选择 runtime | 采集核心不绑定数据库产品，不传递 H2；DDL 仍由现有初始化机制执行 |
| `utils-support-groovy-starter` + `groovy` | 必带 | 脚本节点与自定义函数的 Groovy 执行运行时 |
| `utils-support-crawler-starter` / `jsoup` | 必带 | 抓取与 DOM 解析能力 |
| `spring-support-datapool-starter` | 必带 | SQL / 入库节点的数据源台账来源（`datasource_info`），迁移期回落老 `collect_datasource` |
| `spring-support-ai-starter` | **非 Maven 依赖** | 仅「AI 生成流程」经 HTTP 调用（`plugin.collect.ai.*`）；默认只在采集后端与 ai-starter 同机部署时可用（本地信任头回环放行） |

### 6.4 完整配置示例（application.yml）

一份可直接粘贴的完整配置（键与默认值均来自 `CollectProperties`，逐项含义见 5.1 / 5.3）：

```yaml
plugin:
  collect:
    enable: true
    default-thread-count: 4
    request-timeout-ms: 30000
    request-retry-times: 1
    sql-allow-write: false
    task-timeout-ms: 1800000
    max-record-per-task: 100000
    preview-length: 500
    node-output-limit: 2000
    exists-batch-size: 500
    script:
      enable: true
    function:
      enable: true
    notify:
      enable: true
    process:
      enable: true
      max-depth: 5
    ai:
      enable: true
      base-url: http://127.0.0.1:8787
      model: deepseek-v4.1-flash
      trust-header: x-nomi-local-trust
      trust-value: collect-designer
      timeout-ms: 180000
    agent:
      enable: true
      timeout-ms: 120000
      failure-strategy: fail
    persistence:
      type: database
      search-enabled: true
      search-index-path: /data/collect/search-index   # 生产建议显式指向稳定盘

# 相关联动配置（非本模块前缀，但直接影响本模块）：
plugin:
  datasource:
    script: true            # 扫描执行 classpath*:db/init/*.sql 建表（ONCE 语义，空库才建）

spring:
  mail:                     # 邮件通知渠道需要；未配置时 email 渠道发送返回可读失败原因
    host: smtp.example.com  # 示例地址，按实际 SMTP 服务填写
    username: your-account
    password: your-password # 占位符，勿写真实凭据
```

生产注意事项：

- **`sql-allow-write` 保持 `false`**：SQL 节点支持 `${'$'}{}` 插值且无语句白名单，插值内容可能来自被抓取页面；写库一律走 `database` 节点（PreparedStatement 绑定）。
- **任务失控保护按数据量评估**：`task-timeout-ms`（默认 30 分钟）与 `max-record-per-task`（默认 10 万条）配合使用——超时防线程挂死，记录上限防结果表被撑爆；分片型大任务适当调大前者。
- **`persistence.search-index-path` 指向稳定盘**：默认落在 `java.io.tmpdir/collect-search-index`，临时目录可能被清理；索引虽可经 `POST /v2/collect/record/search/rebuild` 从结果表重建，但重建有成本。
- **跨机部署时调整 `ai.base-url`**：默认 `http://127.0.0.1:8787` 只适用于采集后端与 ai-starter 同机的形态；分机部署改成可达地址并确认网络与鉴权策略。
- **通知渠道按需启用**：邮件渠道需要 `spring.mail.host` 等配置（示例中的账号口令均为占位符）；webhook 渠道地址在通知渠道管理页配置；站内渠道依赖容器中的消息中心，缺失时自动不注册。
- **Agent 节点失败策略按业务选择**：不允许中断流程的场景用 `skip` 或 `defaultValue`（配合节点 `failureValue`），默认 `fail` 中断流程。
- **`exists-batch-size` 与目标库 `max_allowed_packet` 匹配**：默认 500，目标库包限较小时调小，避免「查已存在」IN 语句超包。
- **生产建议 MySQL**：pom 自带 h2（runtime）便于免外部库启动，仅适合开发与演示；建表由 `plugin.datasource.script` 扫描 `classpath*:db/init/*.sql` 完成（`CREATE TABLE IF NOT EXISTS`，ONCE 语义）。
- **定时排期随本模块提供**：`spring-support-job-starter` 已是编译期依赖；`plugin.job.enable=false` 时排期落到 `LocalOnlyFlowSchedulePort` 兜底，流程可手动执行但无定时触发。
- **优先用运行参数接口调参**：`GET /v2/collect/settings/list` → `PUT /v2/collect/settings` 写 `collect_setting` 立即生效；直接改 yml 需重启生效。
- **两级执行容量**：`CollectExecutionAdmission` 在任务建行前占用实例名额，覆盖手动、定时与草稿入口；流程跨节点并发仍由 `CollectFlowMapper.tryAcquireRunning` 原子控制。准备失败、流程名额不足、正常完成、节点失败与收尾异常都释放实例名额。运行态接口新增 `admittedTasks`、`maxConcurrentTasks`、`rejectedTasks`，计量为单实例，拒绝次数自本进程启动累计。
- **结果写入必须可验证**：`CollectSink.record` 写入失败向引擎抛错，遵循节点异常边与容错策略；未处理的失败使任务失败。失败记录不进入预览、不计产出，超长主键拒绝而非截断。日志与全文索引仍可降级；关闭全文索引后，结果删除和清空继续正常工作。Sink 收尾失败仍尝试写任务终态并释放名额；节点进度串行结算，写库成功后才推进已结算水位。
- **全文检索使用实际索引**：按已有的更新时间排序列与文档序号排序，避免向缺少 DocValues 的 ID 字段排序而使每次查询退回数据库 LIKE；兼容已存在索引，无需为此重建。深分页的扫描量先按 long 计算再检查上限，避免整数乘法溢出绕过限制。
- **任务期限使用本次启动快照**：任务行固化 DSL 指定时限或当时全局默认值，并加一分钟收尾宽限；运行中修改全局设置不改变已提交任务。执行服务只回收超过自身期限的 RUNNING 任务，排期恢复仅重新登记作业，不修改其他实例的任务状态；历史期限为空的行保留待排查。旧库需要执行随包提供的 `V2.1__collect_task_deadline.sql`，不得从修改后的流程配置猜测旧任务期限。
- **数据库与 Redis 部署归属**：2026-11-28 用户指定两者均归 `172.16.9.194`，MySQL 使用 3306，Redis 仅监听 194 本机 `127.0.0.1:6379`；不要沿用旧文档中的 50.192 Docker 地址。194 同机部署应使用回环连接，凭据由部署环境注入。

## 7. 使用场景

**适用：**

- 需要可视化编排的批式数据采集：网页抓取（request/link/extract）、接口拉取、SQL 抽取、脚本加工、去重、条件分支，最后入库（database / neo4j-write / influxdb-write）。
- 想复用调度平台的作业台账做流程级 cron，而不是自建 Quartz：每个流程在 `sys_job` 一行，启停/改 cron/删除自动同步。
- 需要任务级可观测性：节点日志、实时节点状态、质量报告、执行趋势统计、告警规则与多渠道通知。
- 想把采集能力整体嵌入自己的业务系统：加依赖即生效，开关与运行参数齐全。

**不适用 / 慎用：**

- 只需要一个轻量 HTTP 抓取客户端——直接用 `utils-support-crawler-starter` 即可，不必引入 13 张表与整套平台。
- 追求流式、毫秒级实时采集——本模块是任务批式执行 + 结果落库的形态，不是流处理引擎。

**与相邻模块的取舍：**

| 相邻模块 | 取舍结论 |
| --- | --- |
| `spring-support-job-starter` | 本模块直接依赖：流程排期登记到 `sys_job`，到点由调度引擎派发；`plugin.job.enable=false` 时回落本地兜底 |
| `spring-support-datapool-starter` | 数据源台账统一读数据源中心 `datasource_info`，本模块不自建台账（老 `collect_datasource` 仅迁移期回落） |
| `spring-support-ai-starter` | 只在「AI 生成流程」时经 HTTP 调用，不是编译期依赖；AI 节点（`ai` / `agent` shape）按 `@ConditionalOnClass` 自动降级 |
| `spring-api-support-common-system-starter` 的消息中心 | 站内通知复用 `SysMessageService.broadcast → sys_message`，不引 `spring-api-support-common-message-starter`（两者各带一套同名 `SysMessage*`，共存会 `ConflictingBeanDefinitionException`） |

## 8. 扩展点

| 扩展点 | 关键方法 | 注册方式 | 默认实现 |
| --- | --- | --- | --- |
| `CollectShapeExecutor`（节点执行器） | `supportShape()`、`meta()`、`execute(node, context, variables)`、`summary(...)`、`loopParams()`、`defaultOutput(node)` | Spring Bean 或 `@Spi`（`CollectExecutorRegistry` 先收 Spring `ObjectProvider`，再 `ServiceProvider.of(CollectShapeExecutor.class)` 收 `@Spi` 扩展）；新 shape 即新节点类型，设计器工具箱自动出现 | 23 个内置执行器；同 shape 重复注册先到者生效、后到者忽略并告警 |
| `CollectFunctionProvider`（自定义函数来源） | `loadEnabled()` 返回启用函数清单 | Spring Bean 或 `@Spi`；实现要能被采集线程反复调用，代价高请自行缓存；函数名冲突先注册者生效并告警 | `CollectFunctionServiceImpl`（编译校验通过才允许入库） |
| `CollectFlowProvider`（子流程来源） | `load(flowId)` 返回 `CollectFlowRef` | Spring Bean 或 `@Spi`（例如从 XML 或资源文件加载子流程） | `CollectFlowServiceImpl` |
| `CollectNotifyChannel`（通知渠道） | `channel()`、`label()`、`targetHint()`、`send(CollectNotifyMessage)`（失败返回 `MessageResponse.failure`，不要抛出） | Spring Bean 或 `@Spi("渠道名")`；注册后直接出现在 `/v2/collect/notice/channels`，Spring 侧优先 | `CollectEmailNotifyChannel` / `CollectWebhookNotifyChannel` / `CollectStationNotifyChannel` |
| `CollectFlowSchedulePort`（排期端口） | `schedulingAvailable()`、`declare(spec)`、`remove(jobKey)`、`changeStatus(...)`、`runtime(jobKey)`、`listRuntimes()`、`removeLegacyTick()` | 注册同类型 Bean 即优先，方法签名只用中立类型 | 本模块 `JobFlowSchedulePort`（sys_job 台账）/ `LocalOnlyFlowSchedulePort`（兜底） |
| `CollectSink`（执行落库通道） | `nodeLog(...)`、`record(entry)`、`trace(message)` | 实现后由服务层在任务启动时注入 `CollectContext`；引擎不依赖 Mapper，便于单测换内存实现 | `CollectDatabaseSink`（非 Bean，每任务一实例） |
| `CollectDedupStore`（判重存储） | `seen(flowId, global, key)` | 服务层实现；引擎侧只认接口 | `CollectRecordDedupStore`（基于 `collect_record`） |
| `JobAlarmNotifier`（调度告警适配） | `type()`、`notify(JobAlarmMessage)` | 注册 Spring Bean 即被调度执行器调用 | 本模块 `CollectJobEmailAlarmNotifier` / `CollectJobWebhookAlarmNotifier` |

> 自定义函数在脚本里以 `fn.名字(...)` 调用，在任意节点参数里以 `${'$'}{名字(...)}` 调用，两条路共用同一张函数表；注册表缓存 5 秒过期，写入方调用 `CollectFunctionRegistry.invalidate()` 立即生效，函数递归超过 8 层直接拒绝。

## 9. 常见问题

- **整个平台没起来 / 接口 404**：先确认 `plugin.collect.enable` 未被置为 `false`（默认 `true`）。自动装配与 14 个 Controller 都挂在这一个开关上。函数管理接口不可用则检查 `plugin.collect.function.enable`（该开关关闭时 `CollectFunctionServiceImpl` 不装配，而函数管理接口强依赖它）；工具箱缺脚本 / 子流程 / AI / Agent 节点分别检查 `plugin.collect.script.enable`、`plugin.collect.process.enable`、`plugin.collect.ai.enable`、`plugin.collect.agent.enable`（`ai` 与 `agent` 还要求类路径存在 ai-starter 的 `AiChatFacadeService` / `AgentRegistry`，缺类时自动不注册）。
- **定时排期不生效**：确认 `plugin.collect.enable` 与 `plugin.job.enable` 未关闭。排期实现随本模块装配，在 job 自动配置之后、采集本地兜底之前按契约注册，核心不再按实现类名反射查找调度器。持久化由 job-starter 内置的 MyBatis 台账实现；流程修改后仍在派发时读取最新 DSL。
- **表没建**：建表不是本模块自动装配的职责，由 `plugin.datasource.script` 扫描 `classpath*:db/init/*.sql` 执行，ONCE 语义（空库才建，已有库不动结构）。
- **Boot 4 兼容性**：本模块随父 POM 基于 Spring Boot 4.1.2 / Java 25 构建，宿主需同为 Boot 4 / Jakarta 命名空间；自动装配只走 `AutoConfiguration.imports`，无 `spring.factories`。Tomcat MIME 定制使用 Boot 4 新类型（`org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory`），宿主改用 Undertow 等容器时 `yamlMimeMappings` 不会命中。执行派发使用虚拟线程（Java 21+）。MyBatis-Plus 集成由 `spring-support-mybatis-starter` 统一提供，勿在宿主重复引入旧版 `mybatis-plus-boot-starter` 造成双装配。

## 能力矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 10 处 ConditionalOnProperty，collect 总开关另在多控制器重复声明） | 支持 | `plugin.collect.enable`（总开关，`CollectAutoConfiguration` + 全部控制器 + `CollectJobAutoConfiguration` 排期/告警，`havingValue="true"` + `matchIfMissing=true`）、`plugin.collect.agent.enable`、`plugin.collect.ai.enable`、`plugin.collect.function.enable`、`plugin.collect.script.enable`、`plugin.collect.process.enable`、`plugin.collect.notify.enable`（各执行器/通知通道子开关，同款 matchIfMissing）、`plugin.collect.persistence.*`（记录搜索索引存储分流）、`datalake.enabled`（数据湖投递执行器，无 `plugin.` 前缀且无 matchIfMissing，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/collect/alert-rule,/v2/collect/category,/v2/collect/datasource,/v2/collect/designer,/v2/collect/execution,/v2/collect/field,/v2/collect/… |
| SPI 提供（Spi 注解） | 支持 | 注解名：渠道名 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 配置开关

| 开关 | 不配置时 |
| --- | --- |
| `plugin.collect.enable` | `@ConditionalOnProperty(prefix="plugin.collect", name="enable", havingValue="true", matchIfMissing=true)`（`CollectAutoConfiguration` 总装配 + 全部 `/v2/collect/**` 控制器 + `CollectJobAutoConfiguration` 排期与告警通知器，十余处同键重申） | 开启（不配置即整套装配） |
| `plugin.collect.agent.enable` | `@ConditionalOnProperty(prefix="plugin.collect.agent", name="enable", havingValue="true", matchIfMissing=true)`（`CollectAgentExecutor`） | 开启 |
| `plugin.collect.ai.enable` | `@ConditionalOnProperty(prefix="plugin.collect.ai", name="enable", havingValue="true", matchIfMissing=true)`（`CollectAiExecutor`） | 开启 |
| `plugin.collect.function.enable` | `@ConditionalOnProperty(prefix="plugin.collect.function", name="enable", havingValue="true", matchIfMissing=true)`（`CollectFunctionServiceImpl`） | 开启 |
| `plugin.collect.script.enable` | `@ConditionalOnProperty(prefix="plugin.collect.script", name="enable", havingValue="true", matchIfMissing=true)`（`CollectScriptExecutor`） | 开启 |
| `plugin.collect.process.enable` | `@ConditionalOnProperty(prefix="plugin.collect.process", name="enable", havingValue="true", matchIfMissing=true)`（`CollectProcessExecutor`） | 开启 |
| `plugin.collect.notify.enable` | `@ConditionalOnProperty(prefix="plugin.collect.notify", name="enable", havingValue="true", matchIfMissing=true)`（Webhook/站内信/邮件三通知通道共用此键） | 开启 |
| `plugin.collect.persistence.*` | `CollectRecordSearchIndex` 按 `plugin.collect.persistence` 存储类型分流（非布尔开关，未配置走模块缺省存储） | 缺省存储（未配按缺省后端） |
| `datalake.enabled` | `@ConditionalOnProperty(name="datalake.enabled", havingValue="true")`（`CollectDatalakeExecutor`，无 `plugin.` 前缀、无 matchIfMissing，与数据湖管理面同键） | 关闭（不装数据湖投递执行器） |

