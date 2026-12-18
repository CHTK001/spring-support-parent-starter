# MODULE.md

模块：spring-support-trace-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-trace-starter｜构建：pom.xml｜最后更新：2026-12-18

## 1. 模块说明

链路追踪在 Spring 宿主的**接入层**：把 `utils-support-trace-starter`（追踪契约）、`utils-support-trace-mdc-starter`（MDC 标识）、`utils-support-trace-query-starter`（查询模型）装配进 Web 宿主——注册 MDC 过滤器、暴露只读查询端点 `/v2/trace/**`。追踪实现（SkyWalking / OpenTelemetry / 内存）按 SPI 由宿主或 `spring-support-logger-*` 提供，本模块不实现协议、不落库。

- 上游（本仓/外部）：`utils-support-trace-starter`、`utils-support-trace-query-starter`、`utils-support-trace-mdc-starter`、`utils-support-spring-starter`、`spring-boot-webmvc`、`spring-boot-autoconfigure`（`jakarta.servlet-api` provided）。
- 下游：本仓无模块直接依赖（由宿主按需引入）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `com.chua.starter.trace.TraceAutoConfiguration`；Bean `traceMdcFilter`（`FilterRegistrationBean<MdcHandlerFilter>`）。
- 与相邻模块的协作：链路标识进 MDC 后由 `spring-support-logger-starter` 的事件聚合读取（`otelTraceId/otelSpanId`），`provider` 名（`skywalking` / `opentelemetry`）取自 `utils-support-trace-starter` 的 `TraceContextProvider` SPI。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 请求链路标识注入 MDC | 支持 | `filter/MdcHandlerFilter.java`；`TraceAutoConfiguration#traceMdcFilter` 注册为 `FilterRegistrationBean` |
| 追踪上下文读写 | 支持 | `context/TraceContexts.java`，按 provider 名读取 `TraceContextProvider` |
| 只读查询端点 `/v2/trace/spans`、`/search`、`/topology`、`/recent`、`/recent/trace-ids` | 支持 | `controller/TraceQueryController.java`（类级 `@RequestMapping("/v2/trace")`） |
| 追踪数据存储 | 不支持 | 本模块不落库；数据来自所用 provider 实现（日志聚合或 APM 后端） |
| 自动配置登记 | 支持 | `src/main/resources/META-INF/spring/...AutoConfiguration.imports` 一行 `com.chua.starter.trace.TraceAutoConfiguration` |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块不提供 SPI 实现（消费 `com.chua.common.support.trace.TraceContextProvider`） | skywalking / opentelemetry / 内存 | 由 `spring-support-logger-*` 或宿主提供 | spring-support-parent-starter / 宿主 | 支持（消费） | `TraceContexts` 按名读取 provider；本模块 `META-INF/extensions` 为空 |

## 4. 任务：已完成

- ~~补齐模块上下文文档~~（2026-12-18，证据：七章结构与编码校验；`docs/architecture.md`、`dependencies.md`、`annotations.md`、`configuration.md`、`beans.md` 由 `ops/gen-module-arch-docs.mjs` 生成）

## 5. 任务：进行中

- （无）

## 6. 任务：未完成

- 查询端点返回字段与各 provider 实际能力的对应关系未逐项验收（原因：需要宿主演活 SkyWalking/OTel 后端；前置：宿主接入真实 APM 后端后按 `/v2/trace/*` 逐端点实测）

## 7. 上下文说明（大任务后必更新）

- 关键类：`TraceAutoConfiguration`（唯一装配点，注册 `traceMdcFilter`）、`MdcHandlerFilter`（MDC 注入）、`TraceContexts`（provider 名 → 上下文读取）、`TraceQueryController`（`/v2/trace/**` 五个只读端点）。
- 当前有效口径：本模块只管「接入 + 查询外壳」，追踪实现按 SPI 由外部提供；没有配置项（无 `@ConfigurationProperties`，见 `docs/configuration.md`），开关由宿主是否引入本模块决定。
- 易踩坑：`AutoConfiguration.imports` 的文件名与内容都是契约，写错会整份不生效且无报错；查询端点的数据依赖 provider，未接入时不要把它当「无数据」缺陷。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
