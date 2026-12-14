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
| MDC traceId/parentTraceId 透传（线程池、HttpClient、RestTemplate） | 支持 | `com.chua.starter.common.support.log.MdcTaskDecorator`、`HttpClientTraceIdInterceptor`、`RestTemplateTraceIdInterceptor`；探针 `temp/logger-ui-accept/TracePropagationProbe.java` 12/12 |
| 请求入口接收父链路 | 支持 | `MdcHandlerFilter` 读取 `x-parent-trace-id` 写入 MDC |
| 功能矩阵全量扫描 | 未实测 | 待扫端点/入口后逐行填依据 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| `com.chua.common.support.trace.TraceContextProvider`（消费） | skywalking / opentelemetry | 由桥接模块提供 | spring-support-logger-opentelemetry-starter / spring-support-logger-skywalking-starter | 支持 | `TraceContexts` 按名读取并写入 MDC |
| 待扫描填充 | - | - | spring-support-logger-starter | 未实测 | 待扫 `META-INF/extensions` 索引与 `@Spi` 后填 |

## 4. 任务：已完成

- ~~traceId + parentTraceId 三处埋点（线程池、HttpClient、RestTemplate）与 194 发版复测~~（2026-12-14，证据：mvn compile SUCCESS；本地探针 12/12；194 热补后 8082 providers/stats/traces 200）

## 5. 任务：进行中

- 重新发版升级到 194 并重跑真实链路（开始 2026-12-14；下一步：停 PID 精确替换 logger/common jar，保留 utils-common 热补方法后重启 8082 并复测 providers/stats/traces 与三处透传探针）
- Logger 六页生产级浏览器验收单实例复跑（开始 2026-12-14；阻塞：8082 恢复窗口与 8848 preview 单实例稳定性，下一步先验 Stats 单页）

## 6. 任务：未完成

- 功能矩阵与 SPI 矩阵全量扫描填充（原因：文档新建；前置：扫端点/入口与 SPI 索引后逐行填依据）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`MdcHandlerFilter`（入口写 traceId/parentTraceId）、`MdcTaskDecorator`（线程池快照并轮换新 traceId）、`HttpClientTraceIdInterceptor` / `RestTemplateTraceIdInterceptor`（出站双头）、`TraceContexts`（OTel/SkyWalking 写入 MDC）。
- 当前有效口径：当前链路用 `traceId`，父链路用 `parentTraceId`；HTTP 头为 `x-trace-id` 与 `x-parent-trace-id`。线程池任务内生成新 traceId，parent 指向提交方。
- 易踩坑：HttpClient5 的 `addExecInterceptorFirst` 不收 `HttpRequestInterceptor`，必须用 `addRequestInterceptorFirst`；194 lib 里的 utils-common 旧包缺 `ReflectUtils.forNameWithoutInit`，发 logger 新包时必须同批热补该方法所在类。
- 最近一次大任务结论：2026-12-14 已把 logger/common 两个 jar 发到 194 exploded lib，并单类热补 `ReflectUtils`，8082 已恢复 providers/stats/traces 200；本地三处透传探针 12/12。
