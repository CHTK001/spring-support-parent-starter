模块：spring-support-logger-arthas-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-logger-arthas-starter｜构建：pom.xml｜最后更新：2026-12-17

## 1. 模块说明

- 一句话定位：Arthas 4 本进程桥，提供 `OtnlEngine=arthas` 链路读侧与 Arthas 集成日志落 Logger 存储；远程项目诊断仍归 server 模块。
- 依赖方向：上游（本模块依赖）spring-support-logger-starter、utils-support-common-starter、arthas-agent-attach 4.3.5；下游（依赖本模块）宿主按需引入（如 monitor 壳）。
- 边界：归属本模块的是本进程 attach、telnet 受限诊断数据面、链路环形缓冲与集成日志发布；不归属项目台账、主机/SSH 执行、`app.pid` 核对（归 `spring-api-support-common-server-starter` 的 `ArthasMethodDiagnosticProvider`），也不归属任意命令/OGNL 执行（见规则.md R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `LoggerArthasAutoConfiguration`（类名以模块资源为准）。
- 协作契约（与相邻模块）：与 utils 的 `OtnlEngine` SPI 协作（索引 `META-INF/extensions/com.chua.common.support.apm.OtnlEngine` 别名 `arthas`）；与 logger-starter 的 `LoggerEventBus` 协作发布 `LoggerEvent`；**链路标识统一走 trace 门户 `TraceFlow`（`utils-support-trace-starter`），父链路取 `TraceFlow.current()`（缺失回落 MDC），不再自造 ID**；诊断期间把标识写入 `arthas.traceId`/`arthas.spanId`，供 `utils-support-trace-arthas-starter` 的 `ArthasTraceSource` 读取（`TraceFlow.fromSource("arthas")`）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 本进程 attach（ArthasAgent.attach） | 支持 | `LoggerArthasClient.attach()`，默认关、用配置开；失败只降级不抛 |
| 受限方法诊断（trace，1~5 次/1~15 秒/48KiB） | 支持 | `ArthasTelnetClient.trace()` + `ArthasTraceParser.parse()`，校验与 server 侧同口径 |
| 链路数据面（OtnlEngine=arthas） | 支持 | `ArthasOtnlEngine` 读环形缓冲产出 `OtnlTrace/OtnlSpan`；`/v2/logger/trace/spans?provider=arthas` 消费 |
| 集成日志落 Logger 存储 | 支持 | `LoggerArthasClient.publish()` → `LoggerEventBus`，事件 `logger=arthas.diagnostic/arthas.trace` 带 traceId/parentTraceId；2026-12-15 真实 Arthas attach 探针 8/8（9 节点、父链路透传、引擎读回） |
| 拓扑/告警/剖析 | 不支持 | Arthas 无对应数据面，`ArthasOtnlEngine` 诚实返回空（与既有实现约定一致） |
| 远程项目 attach/SSH 诊断 | 不支持 | 归 API 层 server 模块，本桥不实现远程业务（规则 R1/R2） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| com.chua.common.support.apm.OtnlEngine | arthas | ArthasOtnlEngine | spring-support-logger-arthas-starter | 支持 | 索引 `META-INF/extensions/com.chua.common.support.apm.OtnlEngine` 行 `arthas=com.chua.starter.logger.arthas.ArthasOtnlEngine` |

## 4. 任务：已完成

- ~~新建 Logger 专属 Arthas 4 桥模块（attach + telnet 数据面 + 集成日志）~~（2026-12-15，证据：父 POM `<module>`+DM 登记；`mvn -o clean compile` EXIT=0；门户测试 `LoggerArthasBridgeTest` 5/5，断言受限拒绝/结构化解析/父链路透传/集成事件落总线/引擎读侧；编码 BOM=0/NOT_UTF8=0/FFFD=0/ORPHAN=0；未提交未部署）
- ~~接入 trace-parent 门户：`traceId` 改由 `TraceFlow` 生成/派生、父链路读 `TraceFlow.current()`（缺失回落 MDC）、诊断期间写 `arthas.traceId/arthas.spanId` 供 `ArthasTraceSource` 读取~~（2026-12-17，证据：pom 增加 `utils-support-trace-starter` + `utils-support-trace-arthas-starter`；`mvn -o -q -pl spring-support-logger-arthas-starter compile` EXIT=0；`LoggerArthasBridgeTest` 5 run / 0 fail / 0 error / 0 skipped；自带 UUID 造 ID 的 `newTraceId()` 已删除）

## 5. 任务：进行中

- README 按源码完善（2026-12-15 开始）：补齐 SPI 提供、受限诊断口径与 attach 配置说明，与 `LoggerArthasProperties`/`LoggerArthasAutoConfiguration` 源码对齐；下一步：改 README 后回写 §4。
- 暂无

## 6. 任务：未完成

- 宿主页面端到端按钮验收（Drift/浏览器入口）未实测（原因：本轮仅完成后端真实 attach 探针；前置：宿主开启 attach-on-startup 后在页面发起诊断并回读链路/日志）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`LoggerArthasAutoConfiguration`（装配）、`LoggerArthasClient`（attach/诊断/发布）、`ArthasTelnetClient`（受限 telnet）、`ArthasTraceParser`（输出解析）、`ArthasOtnlEngine`（SPI 读侧）、`LoggerArthasHolder`（进程级登记，与 OTel 的 `OpenTelemetryClientHolder` 同范式）。
- 当前有效口径：受限诊断与 server 侧同口径（精确类名/方法名、1~5 次、1~15 秒、48KiB）；链路标识统一由 `TraceFlow` 产出（有父上下文派生 child，否则新建），`parentTraceId` 取 `TraceFlow.current()`，门户上下文缺失才回落 MDC；诊断执行期间 `arthas.traceId/arthas.spanId` 系统属性被临时写入并在 `finally` 还原。
- 易踩坑：SPI 引擎无参构造取不到 Bean，必须走 Holder；attach 默认关（已用 -javaagent 挂载时开会双挂）；attach Map 键必须带 `arthas.` 前缀且 arthas-bin.zip 需在 classpath；telnet 必须先主动协商并等提示符，真实 `trace | plaintext` 只输出树节点行（根 `` `---[耗时]``、子 `+---[耗时]`），无 `ts=` 树头，采样按根节点计数。
- 最近一次大任务结论：2026-12-15 新建本模块，作为 Logger 链路三桥（OTel/SkyWalking/Arthas）之一；真实 Arthas 4.3.5 本进程 attach + trace 链路 + 集成日志探针 8/8 通过；远程诊断仍归 server，本桥不重复实现。2026-12-17 接入 `utils-support-trace-parent` 门户：ID 生成/父链路/来源回写全部收敛到 `TraceFlow` + `ArthasTraceSource`，本模块不再自造 traceId。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
