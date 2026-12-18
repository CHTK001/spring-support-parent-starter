模块：spring-support-parent-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter｜构建：pom.xml｜最后更新：2026-12-16

## 1. 模块说明

- 一句话定位：Spring Boot 3.x企业级应用支持框架，提供模块化的功能组件和开箱即用的集成方案（spring-support-parent-starter，spring-support-parent-starter）
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：无 Spring 装配入口（纯库；依据：无 AutoConfiguration.imports、无 @SpringBootApplication）
- 协作契约：提供 SPI：无；消费 SPI：无（ServiceProvider.of 命中 0 处）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 聚合子模块 spring-support-datasource-starter | 支持 | 构建清单 modules/workspaces：spring-support-datasource-starter |
| 聚合子模块 spring-support-common-starter | 支持 | 构建清单 modules/workspaces：spring-support-common-starter |
| 聚合子模块 spring-support-mail-starter | 支持 | 构建清单 modules/workspaces：spring-support-mail-starter |
| 聚合子模块 spring-support-email-starter | 支持 | 构建清单 modules/workspaces：spring-support-email-starter |
| 聚合子模块 spring-support-oauth-third-starter | 支持 | 构建清单 modules/workspaces：spring-support-oauth-third-starter |
| 聚合子模块 spring-support-collect-starter | 支持 | 构建清单 modules/workspaces：spring-support-collect-starter |
| 聚合子模块 spring-support-ai-starter | 支持 | 构建清单 modules/workspaces：spring-support-ai-starter（2026-12-18 新建，AI 能力底座） |
| 聚合子模块 spring-support-cache-starter | 支持 | 构建清单 modules/workspaces：spring-support-cache-starter |
| 聚合子模块 spring-support-captcha-starter | 支持 | 构建清单 modules/workspaces：spring-support-captcha-starter（2026-12-18 由 spring-support-common-starter 迁出） |
| 聚合子模块 spring-support-mybatis-starter | 支持 | 构建清单 modules/workspaces：spring-support-mybatis-starter |
| 聚合子模块 spring-support-tshark-starter | 支持 | 构建清单 modules/workspaces：spring-support-tshark-starter |
| 聚合子模块 spring-support-oauth-starter | 支持 | 构建清单 modules/workspaces：spring-support-oauth-starter |
| 聚合子模块 spring-support-redis-starter | 支持 | 构建清单 modules/workspaces：spring-support-redis-starter |
| 聚合子模块 spring-support-filesystem-starter | 支持 | 构建清单 modules/workspaces：spring-support-filesystem-starter |
| 聚合子模块 spring-support-swagger-starter | 支持 | 构建清单 modules/workspaces：spring-support-swagger-starter |
| 聚合子模块 spring-support-dispatcher-starter | 支持 | 构建清单 modules/workspaces：spring-support-dispatcher-starter |
| 聚合子模块 spring-support-socket-starter | 支持 | 构建清单 modules/workspaces：spring-support-socket-starter |
| 聚合子模块 spring-support-socket-websocket-starter | 支持 | 构建清单 modules/workspaces：spring-support-socket-websocket-starter |
| 聚合子模块 spring-support-socket-io-starter | 支持 | 构建清单 modules/workspaces：spring-support-socket-io-starter |
| 聚合子模块 spring-support-socket-rsocket-starter | 支持 | 构建清单 modules/workspaces：spring-support-socket-rsocket-starter |
| 聚合子模块 spring-support-socket-sse-starter | 支持 | 构建清单 modules/workspaces：spring-support-socket-sse-starter |
| 聚合子模块 spring-support-rpc-starter | 支持 | 构建清单 modules/workspaces：spring-support-rpc-starter |
| 聚合子模块 spring-support-sync-starter | 支持 | 构建清单 modules/workspaces：spring-support-sync-starter |
| 聚合子模块 spring-support-osgi-starter | 支持 | 构建清单 modules/workspaces：spring-support-osgi-starter |
| 聚合子模块 spring-support-osgi-bundle-starter | 支持 | 构建清单 modules/workspaces：spring-support-osgi-bundle-starter |
| 聚合子模块 spring-support-datalake-starter | 支持 | 构建清单 modules/workspaces：spring-support-datalake-starter |
| 聚合子模块 spring-support-delta-lake-starter | 支持 | 构建清单 modules/workspaces：spring-support-delta-lake-starter |
| 聚合子模块 spring-support-discovery-starter | 支持 | 构建清单 modules/workspaces：spring-support-discovery-starter |
| 聚合子模块 spring-support-docker-starter | 支持 | 构建清单 modules/workspaces：spring-support-docker-starter |
| 聚合子模块 spring-support-scatter-starter | 支持 | 构建清单 modules/workspaces：spring-support-scatter-starter |
| 聚合子模块 spring-support-configcenter-starter | 支持 | 构建清单 modules/workspaces：spring-support-configcenter-starter |
| 聚合子模块 spring-support-datasearch-starter | 支持 | 构建清单 modules/workspaces：spring-support-datasearch-starter |
| 聚合子模块 spring-support-logger-starter | 支持 | 构建清单 modules/workspaces：spring-support-logger-starter |
| 聚合子模块 spring-support-tencent-starter | 支持 | 构建清单 modules/workspaces：spring-support-tencent-starter |
| 聚合子模块 spring-support-aliyun-starter | 支持 | 构建清单 modules/workspaces：spring-support-aliyun-starter |
| 聚合子模块 spring-support-ssh-starter | 支持 | 构建清单 modules/workspaces：spring-support-ssh-starter |
| 聚合子模块 spring-support-job-starter | 支持 | 构建清单 modules/workspaces：spring-support-job-starter |
| 聚合子模块 spring-support-asynctask-starter | 支持 | 构建清单 modules/workspaces：spring-support-asynctask-starter |
| 聚合子模块 spring-support-tunnel-starter | 支持 | 构建清单 modules/workspaces：spring-support-tunnel-starter |
| 聚合子模块 spring-support-tunnel-ngrok-starter | 支持 | 构建清单 modules/workspaces：spring-support-tunnel-ngrok-starter |
| 聚合子模块 spring-support-tunnel-cloudflared-starter | 支持 | 构建清单 modules/workspaces：spring-support-tunnel-cloudflared-starter |
| 聚合子模块 spring-support-tunnel-tailscale-starter | 支持 | 构建清单 modules/workspaces：spring-support-tunnel-tailscale-starter |
| 聚合子模块 spring-support-datapool-starter | 支持 | 构建清单 modules/workspaces：spring-support-datapool-starter |
| 聚合子模块 spring-support-mcp-starter | 支持 | 构建清单 modules/workspaces：spring-support-mcp-starter |
| 聚合子模块 spring-support-support-starter | 支持 | 构建清单 modules/workspaces：spring-support-support-starter |
| 聚合子模块 spring-support-control-starter | 支持 | 构建清单 modules/workspaces：spring-support-control-starter |
| 聚合子模块 spring-support-cdp-starter | 支持 | 构建清单 modules/workspaces：spring-support-cdp-starter |
| 聚合子模块 spring-support-ai-training-starter | 支持 | 构建清单 modules/workspaces：spring-support-ai-training-starter |
| 聚合子模块 spring-support-ueba-starter | 支持 | 构建清单 modules/workspaces：spring-support-ueba-starter |
| 聚合子模块 spring-support-logger-opentelemetry-starter | 支持 | 构建清单 modules/workspaces：spring-support-logger-opentelemetry-starter |
| 聚合子模块 spring-support-logger-skywalking-starter | 支持 | 构建清单 modules/workspaces：spring-support-logger-skywalking-starter |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 无 | - | - | spring-support-parent-starter | 不支持 | 扫描依据：META-INF/extensions 索引 0 条、@Spi 命中 0 处（无 @Spi 登记）、ServiceProvider.of 命中 0 处；本模块无 SPI 提供与消费 |

## 4. 任务：已完成

- ~~功能矩阵与 SPI 矩阵扫描填充~~（2026-12-14，证据：源码扫描 SPI 索引/@Spi/端点/依赖，汇总 temp/module-fill-report.txt；gen-module-docs -Verify）
- ~~通用 Native 跳过守卫（与 api/utils 两仓根同批）~~（2026-12-15，证据：根 `native` profile 默认 `chua.native.skip=true` + 两处 skip 绑定 + `-H:+ReportExceptionStackTraces`；本仓唯一宿主 `spring-support-job-starter` 已声明 `JobSchedulerApplication` 并置 `false`，另两个入口 `JobExecutorApplication/JobSingleApplication` 仍需宿主侧分别指定主类；13 个改动 POM 编码全绿；根 POM 已 `install`）
- ~~Native 类初始化参数（与 api/utils 两仓根同批）~~（2026-12-15，证据：SSHD `RootedFileSystemProvider`/`SftpFileSystemProviderFacade`、`ch.qos.logback`（含 `classic.Logger`/`core.spi.ContextAwareBase`）与 `org.apache.felix.framework` 的 `--initialize-at-build-time` 已入根 POM；api 仓 scheduler 用同一组参数构建到 `NATIVE_EXIT=0`）
- ~~`AuthClientConfiguration` 的 Native CGLIB 缺口~~（2026-12-16，证据：system Native 运行报 `CGLIB runtime enhancement not supported ... AuthClientConfiguration$$SpringCGLIB$$0`；该类无 `this.xxx()` 互调，改为 `@Configuration(proxyBeanMethods = false)` 后不再需要 CGLIB，模块 `mvn -o install` EXIT=0）
- ~~根 POM 追加 Fastjson2 build-time 初始化~~（2026-12-16，证据：system Native 首次构建报 `ObjectReaderBaseModule` 进 image heap；三仓根 `buildArgs` 增加 `--initialize-at-build-time=com.alibaba.fastjson2` 后 system 构建 `BUILD_SUCCESS`（12m23s，exe 431.8MB））

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- job-starter 三个 Native 主类入口需拆 profile 或由宿主分别指定主类。
- `AuthClientConfiguration` 改为 `proxyBeanMethods = false` 后，需在 system 的 Native 产物上复验（构建+冒烟）。

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：未识别到显式入口类（见 §2 扫描范围）
- 当前有效口径：SPI 口径：ServiceProvider + META-INF/extensions 索引 + @Spi，名称规范化大写（全局 §SPI 口径）；直接依赖 0 个内部模块
- 易踩坑：本仓其余模块为 starter 库，只随宿主进镜像，不单独产出二进制；job-starter 三个主类不能同时选定单一 Native 主类，需拆 profile 或由宿主分别指定；显式 `-Pnative` 无法用 `activation/property` 拦，由插件层 `chua.native.skip` 真正跳过。
- Native 类初始化口径（2026-12-15 实证）：本仓 `osgi`/`ssh` 等模块的 provider 会被 JDK 的 `installedProviders` 在 build-time 捕获，须 `--initialize-at-build-time` 对应 provider 类；其静态 Logger 会连带 logback 与 Felix 静态状态，三者必须同批 build-time 初始化（把 `java.nio.file.spi.FileSystemProvider` 设成 run-time 只会把冲突转移给 `WindowsFileSystemProvider`）。
- 最近一次大任务结论：2026-12-15 通用 Native 跳过守卫与 api/utils 三仓根同批落地（证据见 §4）。

## 模块文档索引（自动生成，2026-12-18）

每个模块的 `docs/` 下都有五份文档：`architecture.md`（架构图 + 使用流程）、`dependencies.md`（上游/下游/外部 starter）、`annotations.md`（注解清单与用法）、`configuration.md`（`@ConfigurationProperties` 全量字段）、`beans.md`（`@Bean` 清单与条件）。共 **56** 个模块。

<!-- module-doc-index:start -->
| 模块 | 文档 |
| --- | --- |
| `spring-support-ai-starter` | [架构](spring-support-ai-starter/docs/architecture.md) · [依赖](spring-support-ai-starter/docs/dependencies.md) · [注解](spring-support-ai-starter/docs/annotations.md) · [配置](spring-support-ai-starter/docs/configuration.md) · [Bean](spring-support-ai-starter/docs/beans.md) |
| `spring-support-ai-training-starter` | [架构](spring-support-ai-training-starter/docs/architecture.md) · [依赖](spring-support-ai-training-starter/docs/dependencies.md) · [注解](spring-support-ai-training-starter/docs/annotations.md) · [配置](spring-support-ai-training-starter/docs/configuration.md) · [Bean](spring-support-ai-training-starter/docs/beans.md) |
| `spring-support-aliyun-starter` | [架构](spring-support-aliyun-starter/docs/architecture.md) · [依赖](spring-support-aliyun-starter/docs/dependencies.md) · [注解](spring-support-aliyun-starter/docs/annotations.md) · [配置](spring-support-aliyun-starter/docs/configuration.md) · [Bean](spring-support-aliyun-starter/docs/beans.md) |
| `spring-support-asynctask-starter` | [架构](spring-support-asynctask-starter/docs/architecture.md) · [依赖](spring-support-asynctask-starter/docs/dependencies.md) · [注解](spring-support-asynctask-starter/docs/annotations.md) · [配置](spring-support-asynctask-starter/docs/configuration.md) · [Bean](spring-support-asynctask-starter/docs/beans.md) |
| `spring-support-cache-starter` | [架构](spring-support-cache-starter/docs/architecture.md) · [依赖](spring-support-cache-starter/docs/dependencies.md) · [注解](spring-support-cache-starter/docs/annotations.md) · [配置](spring-support-cache-starter/docs/configuration.md) · [Bean](spring-support-cache-starter/docs/beans.md) |
| `spring-support-captcha-starter` | [架构](spring-support-captcha-starter/docs/architecture.md) · [依赖](spring-support-captcha-starter/docs/dependencies.md) · [注解](spring-support-captcha-starter/docs/annotations.md) · [配置](spring-support-captcha-starter/docs/configuration.md) · [Bean](spring-support-captcha-starter/docs/beans.md) |
| `spring-support-cdp-starter` | [架构](spring-support-cdp-starter/docs/architecture.md) · [依赖](spring-support-cdp-starter/docs/dependencies.md) · [注解](spring-support-cdp-starter/docs/annotations.md) · [配置](spring-support-cdp-starter/docs/configuration.md) · [Bean](spring-support-cdp-starter/docs/beans.md) |
| `spring-support-collect-starter` | [架构](spring-support-collect-starter/docs/architecture.md) · [依赖](spring-support-collect-starter/docs/dependencies.md) · [注解](spring-support-collect-starter/docs/annotations.md) · [配置](spring-support-collect-starter/docs/configuration.md) · [Bean](spring-support-collect-starter/docs/beans.md) |
| `spring-support-common-starter` | [架构](spring-support-common-starter/docs/architecture.md) · [依赖](spring-support-common-starter/docs/dependencies.md) · [注解](spring-support-common-starter/docs/annotations.md) · [配置](spring-support-common-starter/docs/configuration.md) · [Bean](spring-support-common-starter/docs/beans.md) |
| `spring-support-configcenter-starter` | [架构](spring-support-configcenter-starter/docs/architecture.md) · [依赖](spring-support-configcenter-starter/docs/dependencies.md) · [注解](spring-support-configcenter-starter/docs/annotations.md) · [配置](spring-support-configcenter-starter/docs/configuration.md) · [Bean](spring-support-configcenter-starter/docs/beans.md) |
| `spring-support-control-starter` | [架构](spring-support-control-starter/docs/architecture.md) · [依赖](spring-support-control-starter/docs/dependencies.md) · [注解](spring-support-control-starter/docs/annotations.md) · [配置](spring-support-control-starter/docs/configuration.md) · [Bean](spring-support-control-starter/docs/beans.md) |
| `spring-support-datalake-starter` | [架构](spring-support-datalake-starter/docs/architecture.md) · [依赖](spring-support-datalake-starter/docs/dependencies.md) · [注解](spring-support-datalake-starter/docs/annotations.md) · [配置](spring-support-datalake-starter/docs/configuration.md) · [Bean](spring-support-datalake-starter/docs/beans.md) |
| `spring-support-datapool-starter` | [架构](spring-support-datapool-starter/docs/architecture.md) · [依赖](spring-support-datapool-starter/docs/dependencies.md) · [注解](spring-support-datapool-starter/docs/annotations.md) · [配置](spring-support-datapool-starter/docs/configuration.md) · [Bean](spring-support-datapool-starter/docs/beans.md) |
| `spring-support-datasearch-starter` | [架构](spring-support-datasearch-starter/docs/architecture.md) · [依赖](spring-support-datasearch-starter/docs/dependencies.md) · [注解](spring-support-datasearch-starter/docs/annotations.md) · [配置](spring-support-datasearch-starter/docs/configuration.md) · [Bean](spring-support-datasearch-starter/docs/beans.md) |
| `spring-support-datasource-starter` | [架构](spring-support-datasource-starter/docs/architecture.md) · [依赖](spring-support-datasource-starter/docs/dependencies.md) · [注解](spring-support-datasource-starter/docs/annotations.md) · [配置](spring-support-datasource-starter/docs/configuration.md) · [Bean](spring-support-datasource-starter/docs/beans.md) |
| `spring-support-discovery-starter` | [架构](spring-support-discovery-starter/docs/architecture.md) · [依赖](spring-support-discovery-starter/docs/dependencies.md) · [注解](spring-support-discovery-starter/docs/annotations.md) · [配置](spring-support-discovery-starter/docs/configuration.md) · [Bean](spring-support-discovery-starter/docs/beans.md) |
| `spring-support-dispatcher-starter` | [架构](spring-support-dispatcher-starter/docs/architecture.md) · [依赖](spring-support-dispatcher-starter/docs/dependencies.md) · [注解](spring-support-dispatcher-starter/docs/annotations.md) · [配置](spring-support-dispatcher-starter/docs/configuration.md) · [Bean](spring-support-dispatcher-starter/docs/beans.md) |
| `spring-support-docker-starter` | [架构](spring-support-docker-starter/docs/architecture.md) · [依赖](spring-support-docker-starter/docs/dependencies.md) · [注解](spring-support-docker-starter/docs/annotations.md) · [配置](spring-support-docker-starter/docs/configuration.md) · [Bean](spring-support-docker-starter/docs/beans.md) |
| `spring-support-email-starter` | [架构](spring-support-email-starter/docs/architecture.md) · [依赖](spring-support-email-starter/docs/dependencies.md) · [注解](spring-support-email-starter/docs/annotations.md) · [配置](spring-support-email-starter/docs/configuration.md) · [Bean](spring-support-email-starter/docs/beans.md) |
| `spring-support-filesystem-starter` | [架构](spring-support-filesystem-starter/docs/architecture.md) · [依赖](spring-support-filesystem-starter/docs/dependencies.md) · [注解](spring-support-filesystem-starter/docs/annotations.md) · [配置](spring-support-filesystem-starter/docs/configuration.md) · [Bean](spring-support-filesystem-starter/docs/beans.md) |
| `spring-support-inspur-starter` | [架构](spring-support-inspur-starter/docs/architecture.md) · [依赖](spring-support-inspur-starter/docs/dependencies.md) · [注解](spring-support-inspur-starter/docs/annotations.md) · [配置](spring-support-inspur-starter/docs/configuration.md) · [Bean](spring-support-inspur-starter/docs/beans.md) |
| `spring-support-job-starter` | [架构](spring-support-job-starter/docs/architecture.md) · [依赖](spring-support-job-starter/docs/dependencies.md) · [注解](spring-support-job-starter/docs/annotations.md) · [配置](spring-support-job-starter/docs/configuration.md) · [Bean](spring-support-job-starter/docs/beans.md) |
| `spring-support-logger-arthas-starter` | [架构](spring-support-logger-arthas-starter/docs/architecture.md) · [依赖](spring-support-logger-arthas-starter/docs/dependencies.md) · [注解](spring-support-logger-arthas-starter/docs/annotations.md) · [配置](spring-support-logger-arthas-starter/docs/configuration.md) · [Bean](spring-support-logger-arthas-starter/docs/beans.md) |
| `spring-support-logger-opentelemetry-starter` | [架构](spring-support-logger-opentelemetry-starter/docs/architecture.md) · [依赖](spring-support-logger-opentelemetry-starter/docs/dependencies.md) · [注解](spring-support-logger-opentelemetry-starter/docs/annotations.md) · [配置](spring-support-logger-opentelemetry-starter/docs/configuration.md) · [Bean](spring-support-logger-opentelemetry-starter/docs/beans.md) |
| `spring-support-logger-skywalking-starter` | [架构](spring-support-logger-skywalking-starter/docs/architecture.md) · [依赖](spring-support-logger-skywalking-starter/docs/dependencies.md) · [注解](spring-support-logger-skywalking-starter/docs/annotations.md) · [配置](spring-support-logger-skywalking-starter/docs/configuration.md) · [Bean](spring-support-logger-skywalking-starter/docs/beans.md) |
| `spring-support-logger-starter` | [架构](spring-support-logger-starter/docs/architecture.md) · [依赖](spring-support-logger-starter/docs/dependencies.md) · [注解](spring-support-logger-starter/docs/annotations.md) · [配置](spring-support-logger-starter/docs/configuration.md) · [Bean](spring-support-logger-starter/docs/beans.md) |
| `spring-support-lowcode-starter` | [架构](spring-support-lowcode-starter/docs/architecture.md) · [依赖](spring-support-lowcode-starter/docs/dependencies.md) · [注解](spring-support-lowcode-starter/docs/annotations.md) · [配置](spring-support-lowcode-starter/docs/configuration.md) · [Bean](spring-support-lowcode-starter/docs/beans.md) |
| `spring-support-mail-starter` | [架构](spring-support-mail-starter/docs/architecture.md) · [依赖](spring-support-mail-starter/docs/dependencies.md) · [注解](spring-support-mail-starter/docs/annotations.md) · [配置](spring-support-mail-starter/docs/configuration.md) · [Bean](spring-support-mail-starter/docs/beans.md) |
| `spring-support-mcp-starter` | [架构](spring-support-mcp-starter/docs/architecture.md) · [依赖](spring-support-mcp-starter/docs/dependencies.md) · [注解](spring-support-mcp-starter/docs/annotations.md) · [配置](spring-support-mcp-starter/docs/configuration.md) · [Bean](spring-support-mcp-starter/docs/beans.md) |
| `spring-support-mybatis-starter` | [架构](spring-support-mybatis-starter/docs/architecture.md) · [依赖](spring-support-mybatis-starter/docs/dependencies.md) · [注解](spring-support-mybatis-starter/docs/annotations.md) · [配置](spring-support-mybatis-starter/docs/configuration.md) · [Bean](spring-support-mybatis-starter/docs/beans.md) |
| `spring-support-oauth-starter` | [架构](spring-support-oauth-starter/docs/architecture.md) · [依赖](spring-support-oauth-starter/docs/dependencies.md) · [注解](spring-support-oauth-starter/docs/annotations.md) · [配置](spring-support-oauth-starter/docs/configuration.md) · [Bean](spring-support-oauth-starter/docs/beans.md) |
| `spring-support-oauth-third-starter` | [架构](spring-support-oauth-third-starter/docs/architecture.md) · [依赖](spring-support-oauth-third-starter/docs/dependencies.md) · [注解](spring-support-oauth-third-starter/docs/annotations.md) · [配置](spring-support-oauth-third-starter/docs/configuration.md) · [Bean](spring-support-oauth-third-starter/docs/beans.md) |
| `spring-support-osgi-bundle-starter` | [架构](spring-support-osgi-bundle-starter/docs/architecture.md) · [依赖](spring-support-osgi-bundle-starter/docs/dependencies.md) · [注解](spring-support-osgi-bundle-starter/docs/annotations.md) · [配置](spring-support-osgi-bundle-starter/docs/configuration.md) · [Bean](spring-support-osgi-bundle-starter/docs/beans.md) |
| `spring-support-osgi-starter` | [架构](spring-support-osgi-starter/docs/architecture.md) · [依赖](spring-support-osgi-starter/docs/dependencies.md) · [注解](spring-support-osgi-starter/docs/annotations.md) · [配置](spring-support-osgi-starter/docs/configuration.md) · [Bean](spring-support-osgi-starter/docs/beans.md) |
| `spring-support-pay-starter` | [架构](spring-support-pay-starter/docs/architecture.md) · [依赖](spring-support-pay-starter/docs/dependencies.md) · [注解](spring-support-pay-starter/docs/annotations.md) · [配置](spring-support-pay-starter/docs/configuration.md) · [Bean](spring-support-pay-starter/docs/beans.md) |
| `spring-support-redis-starter` | [架构](spring-support-redis-starter/docs/architecture.md) · [依赖](spring-support-redis-starter/docs/dependencies.md) · [注解](spring-support-redis-starter/docs/annotations.md) · [配置](spring-support-redis-starter/docs/configuration.md) · [Bean](spring-support-redis-starter/docs/beans.md) |
| `spring-support-rpc-starter` | [架构](spring-support-rpc-starter/docs/architecture.md) · [依赖](spring-support-rpc-starter/docs/dependencies.md) · [注解](spring-support-rpc-starter/docs/annotations.md) · [配置](spring-support-rpc-starter/docs/configuration.md) · [Bean](spring-support-rpc-starter/docs/beans.md) |
| `spring-support-scatter-starter` | [架构](spring-support-scatter-starter/docs/architecture.md) · [依赖](spring-support-scatter-starter/docs/dependencies.md) · [注解](spring-support-scatter-starter/docs/annotations.md) · [配置](spring-support-scatter-starter/docs/configuration.md) · [Bean](spring-support-scatter-starter/docs/beans.md) |
| `spring-support-socket-io-starter` | [架构](spring-support-socket-io-starter/docs/architecture.md) · [依赖](spring-support-socket-io-starter/docs/dependencies.md) · [注解](spring-support-socket-io-starter/docs/annotations.md) · [配置](spring-support-socket-io-starter/docs/configuration.md) · [Bean](spring-support-socket-io-starter/docs/beans.md) |
| `spring-support-socket-rsocket-starter` | [架构](spring-support-socket-rsocket-starter/docs/architecture.md) · [依赖](spring-support-socket-rsocket-starter/docs/dependencies.md) · [注解](spring-support-socket-rsocket-starter/docs/annotations.md) · [配置](spring-support-socket-rsocket-starter/docs/configuration.md) · [Bean](spring-support-socket-rsocket-starter/docs/beans.md) |
| `spring-support-socket-sse-starter` | [架构](spring-support-socket-sse-starter/docs/architecture.md) · [依赖](spring-support-socket-sse-starter/docs/dependencies.md) · [注解](spring-support-socket-sse-starter/docs/annotations.md) · [配置](spring-support-socket-sse-starter/docs/configuration.md) · [Bean](spring-support-socket-sse-starter/docs/beans.md) |
| `spring-support-socket-starter` | [架构](spring-support-socket-starter/docs/architecture.md) · [依赖](spring-support-socket-starter/docs/dependencies.md) · [注解](spring-support-socket-starter/docs/annotations.md) · [配置](spring-support-socket-starter/docs/configuration.md) · [Bean](spring-support-socket-starter/docs/beans.md) |
| `spring-support-socket-websocket-starter` | [架构](spring-support-socket-websocket-starter/docs/architecture.md) · [依赖](spring-support-socket-websocket-starter/docs/dependencies.md) · [注解](spring-support-socket-websocket-starter/docs/annotations.md) · [配置](spring-support-socket-websocket-starter/docs/configuration.md) · [Bean](spring-support-socket-websocket-starter/docs/beans.md) |
| `spring-support-ssh-starter` | [架构](spring-support-ssh-starter/docs/architecture.md) · [依赖](spring-support-ssh-starter/docs/dependencies.md) · [注解](spring-support-ssh-starter/docs/annotations.md) · [配置](spring-support-ssh-starter/docs/configuration.md) · [Bean](spring-support-ssh-starter/docs/beans.md) |
| `spring-support-support-starter` | [架构](spring-support-support-starter/docs/architecture.md) · [依赖](spring-support-support-starter/docs/dependencies.md) · [注解](spring-support-support-starter/docs/annotations.md) · [配置](spring-support-support-starter/docs/configuration.md) · [Bean](spring-support-support-starter/docs/beans.md) |
| `spring-support-swagger-starter` | [架构](spring-support-swagger-starter/docs/architecture.md) · [依赖](spring-support-swagger-starter/docs/dependencies.md) · [注解](spring-support-swagger-starter/docs/annotations.md) · [配置](spring-support-swagger-starter/docs/configuration.md) · [Bean](spring-support-swagger-starter/docs/beans.md) |
| `spring-support-sync-starter` | [架构](spring-support-sync-starter/docs/architecture.md) · [依赖](spring-support-sync-starter/docs/dependencies.md) · [注解](spring-support-sync-starter/docs/annotations.md) · [配置](spring-support-sync-starter/docs/configuration.md) · [Bean](spring-support-sync-starter/docs/beans.md) |
| `spring-support-tencent-starter` | [架构](spring-support-tencent-starter/docs/architecture.md) · [依赖](spring-support-tencent-starter/docs/dependencies.md) · [注解](spring-support-tencent-starter/docs/annotations.md) · [配置](spring-support-tencent-starter/docs/configuration.md) · [Bean](spring-support-tencent-starter/docs/beans.md) |
| `spring-support-trace-starter` | [架构](spring-support-trace-starter/docs/architecture.md) · [依赖](spring-support-trace-starter/docs/dependencies.md) · [注解](spring-support-trace-starter/docs/annotations.md) · [配置](spring-support-trace-starter/docs/configuration.md) · [Bean](spring-support-trace-starter/docs/beans.md) |
| `spring-support-travel-starter` | [架构](spring-support-travel-starter/docs/architecture.md) · [依赖](spring-support-travel-starter/docs/dependencies.md) · [注解](spring-support-travel-starter/docs/annotations.md) · [配置](spring-support-travel-starter/docs/configuration.md) · [Bean](spring-support-travel-starter/docs/beans.md) |
| `spring-support-tshark-starter` | [架构](spring-support-tshark-starter/docs/architecture.md) · [依赖](spring-support-tshark-starter/docs/dependencies.md) · [注解](spring-support-tshark-starter/docs/annotations.md) · [配置](spring-support-tshark-starter/docs/configuration.md) · [Bean](spring-support-tshark-starter/docs/beans.md) |
| `spring-support-tunnel-cloudflared-starter` | [架构](spring-support-tunnel-cloudflared-starter/docs/architecture.md) · [依赖](spring-support-tunnel-cloudflared-starter/docs/dependencies.md) · [注解](spring-support-tunnel-cloudflared-starter/docs/annotations.md) · [配置](spring-support-tunnel-cloudflared-starter/docs/configuration.md) · [Bean](spring-support-tunnel-cloudflared-starter/docs/beans.md) |
| `spring-support-tunnel-ngrok-starter` | [架构](spring-support-tunnel-ngrok-starter/docs/architecture.md) · [依赖](spring-support-tunnel-ngrok-starter/docs/dependencies.md) · [注解](spring-support-tunnel-ngrok-starter/docs/annotations.md) · [配置](spring-support-tunnel-ngrok-starter/docs/configuration.md) · [Bean](spring-support-tunnel-ngrok-starter/docs/beans.md) |
| `spring-support-tunnel-starter` | [架构](spring-support-tunnel-starter/docs/architecture.md) · [依赖](spring-support-tunnel-starter/docs/dependencies.md) · [注解](spring-support-tunnel-starter/docs/annotations.md) · [配置](spring-support-tunnel-starter/docs/configuration.md) · [Bean](spring-support-tunnel-starter/docs/beans.md) |
| `spring-support-tunnel-tailscale-starter` | [架构](spring-support-tunnel-tailscale-starter/docs/architecture.md) · [依赖](spring-support-tunnel-tailscale-starter/docs/dependencies.md) · [注解](spring-support-tunnel-tailscale-starter/docs/annotations.md) · [配置](spring-support-tunnel-tailscale-starter/docs/configuration.md) · [Bean](spring-support-tunnel-tailscale-starter/docs/beans.md) |
| `spring-support-ueba-starter` | [架构](spring-support-ueba-starter/docs/architecture.md) · [依赖](spring-support-ueba-starter/docs/dependencies.md) · [注解](spring-support-ueba-starter/docs/annotations.md) · [配置](spring-support-ueba-starter/docs/configuration.md) · [Bean](spring-support-ueba-starter/docs/beans.md) |
<!-- module-doc-index:end -->
