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
| 聚合子模块 spring-support-cache-starter | 支持 | 构建清单 modules/workspaces：spring-support-cache-starter |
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
