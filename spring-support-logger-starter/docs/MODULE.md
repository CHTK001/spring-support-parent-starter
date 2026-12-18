模块：spring-support-logger-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-logger-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：日志采集、MDC 链路上下文与 Logger 端点契约，供宿主统一记录和检索日志。
- 依赖方向：上游（本模块依赖）utils / spring-support-common-starter；下游（依赖本模块）monitor、common 等宿主装配。
- 边界：归属本模块的是日志事件、MDC 透传、trace 聚合与 `/v2/logger/**` 端点；不归属渠道、账号、支付等业务规则（见规则.md R1/R2）。
- 装配入口：`LogConfiguration`、MDC 过滤器与两个 HTTP trace 拦截器。
- 协作契约（与相邻模块）：与 `TraceContexts` 的 OTel/SkyWalking SPI 协作写 MDC；线程池跨线程靠 `MdcTaskDecorator` 快照。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 4 处 ConditionalOnProperty） | 支持 | `plugin.log.enable`（无 matchIfMissing，随包迁移需扫描/Import）、`plugin.log.portal.enabled`（无 matchIfMissing）、`plugin.service-info.enable`（类级，matchIfMissing，随包迁移需扫描/Import）、`plugin.service-info.auth.enable`（Bean 级，无 matchIfMissing，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /service-info,/v2/logger,/stats/stream,/ingest,/trace/register,/trace/report,/trace/unblock,/sdk.js,/stream,/v2/logger/trace/diagnostics,/v2… |
| SPI 提供（索引文件 console×1) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| console | - | DefaultConsole | spring-support-logger-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.common.support.watchlog.console |

## 4. 任务：已完成

- ~~全仓 `Class.forName` 收口到 `ReflectUtils`~~（2026-12-17，证据：本模块 2 处改为 `ReflectUtils.loadClass(...)`（`OperatorResolver` 的 oauth 客户端探测与按名取方法），保留 `ClassNotFoundException` 语义；`mvn -o -q compile -Dmaven.test.skip=true` EXIT=0；BOM=0/严格 UTF-8/U+FFFD=0）

- ~~traceId + parentTraceId 三处埋点（线程池、HttpClient、RestTemplate）与 194 发版复测~~（2026-12-14，证据：mvn compile SUCCESS；本地探针 12/12；194 热补后 8082 providers/stats/traces 200）
- ~~重新发版升级到 194 并重跑真实链路~~（2026-12-14，证据：精确停 PID 27268 后替换 logger/common 双端 SHA256 一致；utils-common 热补后 8082 providers 200；本地探针 12/12；备份 D:\ops\logger-trace-redeploy-20261214-095943）
- ~~操作日志参数敏感字段脱敏（基类唯一落点）~~（2026-12-14，证据：`AbstractLoggerPointcutAdvisor.maskSensitiveParams`，提交 `ec593f372`；`mvn install` SUCCESS；反射探针 MASK_OK/NULL_OK；编码 BOM=False、FFFD=0）
- ~~18170 部署新 logger jar 并落库复验~~（2026-12-14，证据：`D:\apps\system\lib` 替换 269246 字节 SHA256 `EAA2FCEA…739B`、备份 `.bak-20261214-logmask`；真实登录后 `/v2/log/page` 首行与详情弹窗均为 `password:"***"`、无明文，报告 `04-系统\系统管理与IP归属验收\系统管理与IP归属验收.md` 复验节）
- ~~8787 单类注入脱敏并双轮落库复验~~（2026-12-14，证据：旧包单轮注入 `AbstractLoggerPointcutAdvisor`+`OperatorResolver` 两类、条目 155→156、类哈希逐条一致，备份 `.bak-20261214-logmask-inject2`；同步端口固化 19392；连续两轮真实登录最新行均为 `password:"***"`，报告同上 8787 复核节）

- ~~Trace 上下文读取切到追踪门户（`TraceContexts` 不再按名取 `TraceContextProvider`，改为 `TraceFlow.fromSource(name).current()`；`skywalking`/`opentelemetry` 两条 MDC 键与 `LoggerEvent` 聚合口径不变）~~（2026-12-16，证据：`mvn -o -q compile -f spring-support-logger-starter/pom.xml` EXIT=0；门户侧 `TraceFlowPortalTest` 9/9）
- ~~请求边界改由门户开立链路（`MdcHandlerFilter` 不再自己造 UUID：上游 `x-trace-id` 用 `TraceFlow.start(id)` 接续，否则 `start()` 生成；`attach` 经 `trace-mdc` 来源写 `traceId`/`spanId`，收尾 `TraceLogPortal.flushCurrent` + `detach` + `MDC.clear()`）~~（2026-12-17，证据：新增 `MdcHandlerFilterTest` 2/2；logger 模块全量 `mvn -o test` 16 run / 0 fail / 0 error / 0 skipped）
- ~~残留自造链路标识收敛到门户：`MdcTaskDecorator`（线程池任务）、`MdcWebSocketHandlerDecorator`（WS 消息）、`LoggerTraceRegistry`（SDK trace 登记）三处 `UUID.randomUUID()` 改 `TraceFlow.generator(null).newTraceId()`~~（2026-12-17，证据：`mvn -o -q -pl spring-support-logger-starter compile` EXIT=0；`mvn -o test … -Dtest=MdcHandlerFilterTest,LoggerTraceAggregationTest,LoggerIdentityProviderTest` 11 run / 0 fail / 0 error / 0 skipped；扫描 trace/runtime/logger 六个模块，`UUID.randomUUID` 命中带 trace/span/segment 的实现数 = 0，`TraceFlow.*` 调用点 21 处）

## 5. 任务：进行中

- Logger 六页生产级浏览器验收单实例复跑（开始 2026-12-14；阻塞：8082 恢复窗口与 8848 preview 单实例稳定性，下一步先验 Stats 单页）
- ~~新建 `spring-support-logger-arthas-starter`：Arthas 4 本进程桥，提供 `OtnlEngine=arthas` 链路读侧与 Arthas 集成日志落 Logger 存储；远程诊断/项目台账仍归 server 侧 `ArthasMethodDiagnosticProvider`，本桥不重复实现~~（2026-12-15，证据：父 POM 登记；新模块 `mvn -o clean compile` EXIT=0 + 父 POM `validate` EXIT=0；门户测试 5/5；编码 BOM=0/NOT_UTF8=0/FFFD=0；未提交未部署，真实 Arthas 挂载链路未实测）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`MdcHandlerFilter`（入口写 traceId/parentTraceId）、`MdcTaskDecorator`（线程池快照并轮换新 traceId）、`HttpClientTraceIdInterceptor` / `RestTemplateTraceIdInterceptor`（出站双头）、`TraceContexts`（OTel/SkyWalking 写入 MDC）。
- 当前有效口径：当前链路用 `traceId`，父链路用 `parentTraceId`；HTTP 头为 `x-trace-id` 与 `x-parent-trace-id`。线程池任务内生成新 traceId，parent 指向提交方。
- 易踩坑：HttpClient5 的 `addExecInterceptorFirst` 不收 `HttpRequestInterceptor`，必须用 `addRequestInterceptorFirst`；194 lib 里的 utils-common 旧包缺 `ReflectUtils.forNameWithoutInit`，发 logger 新包时必须同批热补该方法所在类。
- 最近一次大任务结论：2026-12-14 已把 logger/common 两个 jar 发到 194 exploded lib，并单类热补 `ReflectUtils`，8082 已恢复 providers/stats/traces 200；本地三处透传探针 12/12。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
