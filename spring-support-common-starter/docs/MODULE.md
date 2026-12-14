模块：spring-support-common-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-common-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：Spring 通用底座装配（异步、消息转换、通用 Bean 与平台契约）。
- 依赖方向：上游（本模块依赖）utils / spring-support-logger-starter；下游（依赖本模块）几乎全部 spring starter 与宿主。
- 边界：归属本模块的是通用装配与契约 Bean；不归属具体业务规则、表结构与端点业务（见规则.md R1/R2）。
- 装配入口：`AsyncThreadPoolConfiguration`、`CommonConfiguration`、`MessageConverterWebMvcConfigurer`。
- 协作契约（与相邻模块）：异步执行器统一挂 `MdcTaskDecorator`；默认 RestTemplate/HttpClient 统一挂 trace 拦截器，业务模块直接注入即可。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 异步线程池 MDC 透传 | 支持 | `AsyncThreadPoolConfiguration` 两个执行器均 `setTaskDecorator(new MdcTaskDecorator())` |
| 默认 RestTemplate trace 拦截器 | 支持 | `CommonConfiguration#restTemplate` 挂 `RestTemplateTraceIdInterceptor`；`MessageConverterWebMvcConfigurer` 去重追加 |
| 默认 CloseableHttpClient trace 拦截器 | 支持 | `CommonConfiguration#closeableHttpClient` 用 `addRequestInterceptorFirst(new HttpClientTraceIdInterceptor())`，缺失才建 |
| 功能矩阵全量扫描 | 未实测 | 待扫端点/入口后逐行填依据 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 待扫描填充 | - | - | spring-support-common-starter | 未实测 | 待扫 `META-INF/extensions` 索引与 `@Spi` 后填 |

## 4. 任务：已完成

- ~~默认 RestTemplate/HttpClient 统一挂 trace 拦截器并发版 194~~（2026-12-14，证据：mvn compile SUCCESS；194 8082 providers/stats/traces 200；本地探针 12/12）

## 5. 任务：进行中

- 重新发版升级到 194 并重跑真实链路（开始 2026-12-14；下一步：停 PID 精确替换 logger/common jar，保留 utils-common 热补方法后重启 8082 并复测 providers/stats/traces 与三处透传探针）
- 配合 Logger 六页生产级验收单实例复跑（开始 2026-12-14；阻塞：8082 恢复窗口与 8848 preview 单实例稳定性）

## 6. 任务：未完成

- 功能矩阵与 SPI 矩阵全量扫描填充（原因：文档新建；前置：扫端点/入口与 SPI 索引后逐行填依据）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`AsyncThreadPoolConfiguration`（双执行器 + TaskDecorator）、`CommonConfiguration`（默认 RestTemplate 与 CloseableHttpClient）。
- 当前有效口径：trace 透传只认 `traceId + parentTraceId` 成对；HTTP 头为 `x-trace-id` / `x-parent-trace-id`。
- 易踩坑：`addExecInterceptorFirst` 只收执行链处理器，`HttpRequestInterceptor` 必须走 `addRequestInterceptorFirst`；194 上若只换 common/logger 而不补 utils-common 的 `ReflectUtils.forNameWithoutInit`，8082 会启动失败。
- 最近一次大任务结论：2026-12-14 已把 common/logger 两个 jar 发到 194 exploded lib，并热补 utils-common 的 `ReflectUtils`，8082 已恢复。
