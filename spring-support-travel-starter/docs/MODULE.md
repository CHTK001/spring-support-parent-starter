模块：spring-support-travel-starter｜仓库：spring-support-parent-starter｜路径：spring-support-travel-starter｜构建：pom.xml｜最后更新：2026-12-17

## 1. 模块说明

时间回溯 Spring 装配：把宿主 `DataSource` 接到 `TimeRawEngine`（JDBC 实现），按配置组装通用清理编排 `CleanFlow`，并暴露 `/v2/travel/**` 回溯端点。

- **依赖方向**：`utils-support-travel-starter`（门户/实现）→ 本模块；不依赖任何业务 starter，不被 utils 反向依赖。
- **边界**：归本模块的是装配与端点；记录模型、存储、捕获、清理提供方归 utils `travel-*`；数据湖订阅与重放业务归 datalake；权限/脱敏/审计未在此层实现（见 §6）。
- **装配入口**：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `TravelAutoConfiguration`；`plugin.travel.enabled` 缺省开启（`matchIfMissing=true`）。
- **协作契约**：消费 `TimeRawEngine`（数据源注入）、`CleanFlow`（策略+触发器）、`TravelCleanProvider`；数据湖 `history` Sink 由同一 `TimeRawEngine` 写入（Sink 接线在宿主服务端，属下一批）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 引擎 Bean（`plugin.travel.engine=jdbc/memory/file` 或 SPI 名） | 支持 | `TravelAutoConfiguration#travelTimeRawEngine`；jdbc 注入 DataSource、file 落盘、其它经 `plugin.travel.url` 接线 |
| 清理编排（策略 + 多触发器） | 支持 | `#travelCleanFlow`：`plugin.travel.clean.retention-days/max-count/triggers/interval-ms/limit`，销毁时 `stop()` |
| 总览/分页变更/单条/行版本/统计/分片/清理预览/执行端点 | 支持 | `TravelController`（`/v2/travel/**`，含 `GET /stats?days=30` 每日聚合）；运行期测试 11/11（真实上下文 + H2） |
| SQL 初始化（两文件制） | 支持 | `db/init/V1.0__init_all_travel.sql`（`travel_seq`）+ `V1.0__initdata_travel.sql`（占位） |
| `/v2/delta-history/**` 兼容读（旧前端） | 支持 | `DeltaCompatController` 读 travel 的 `datalake-event` 并按旧响应形状输出；编译通过，运行期未实测 |
| 捕获启停端点 | 支持 | `TravelCaptureController`（`/v2/travel/captures/**`）+ `TravelCaptureService`；运行期测试覆盖真实启动/停止 |
| 写端点准入（令牌 / 回环 / 私网） | 支持 | `TravelAccessGuard` + `TravelAccessInterceptor`（只拦 `POST /clean`、`/captures/**`）；`TravelAccessGuardTest` 4/4 |
| 权限/脱敏/审计 | 未实测 | 用户级角色鉴权与操作审计未实现（治理在业务侧，见 §6） |

## 3. SPI 支持矩阵

本模块无 SPI 索引提供；消费 utils 门户：

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| `com.chua.travel.spi.TimeRawEngine`（消费） | `jdbc` | `JdbcTimeRawEngine` | utils-support-travel-starter | 支持 | 本模块直接构造并 `withDataSource` 接线（有状态，不走 `getExtension` 单例） |
| `com.chua.common.support.task.clean.CleanProvider`（注册） | `travel` | `TravelCleanProvider` | utils-support-travel-starter | 支持 | `#travelCleanFlow` 显式 `register`（不依赖 SPI 无参实例化） |
| `com.chua.common.support.task.clean.CleanTrigger`（消费） | `scheduled` / `query` / `timewheel` / `threshold` / `on-write` / `manual` | common 实现 | utils-support-common-starter | 支持 | `CleanFlow.startTriggers` 按 `plugin.travel.clean.triggers` 启动多个 |
| `com.chua.travel.spi.ChangeCapture`（消费） | `cdc` / `jdbc-diff` | `CdcChangeCapture` / `JdbcDiffCapture` | utils-support-travel-starter | 支持 | `TravelCaptureService` 按名 `getNewExtension` 启停，记录写入 `TimeRawEngine` |

## 4. 任务：已完成

- ~~时间回溯 Spring 装配 + `/v2/travel/**` 端点 + SQL 初始化~~（2026-12-17，证据：`mvn -o -q compile -f spring-support-travel-starter/pom.xml` EXIT=0；模块已在 spring 根 POM 登记 `<module>` 与 DM）
- ~~旧 `/v2/delta-history/**` 兼容端点迁入本模块，删除旧 deltaLake 两个模块并改接数据湖~~（2026-12-17，证据：`DeltaCompatController` + `Deltalake` 模块目录删除；`spring-support-datalake-starter` 与 `spring-support-travel-starter` `mvn -o -q compile -f` 均 EXIT=0）
- ~~数据湖事件留痕与回溯 Sink 改接时间回溯引擎~~（2026-12-17，证据：`DlServiceRuntime#recordHistory` 写 `TimeRawRecord`；`DatalakeManageAutoConfiguration#datalakeTravelSinkWiring` 注入 `TravelHistorySink`；订阅重放改读 travel）
- ~~捕获启停端点（列表/启动/停止/状态）~~（2026-12-17，证据：`TravelCaptureService` + `TravelCaptureController`；`mvn -o -q compile -f spring-support-travel-starter/pom.xml` EXIT=0）
- ~~运行期装配与端点验证（真实 Spring 上下文 + H2 + jdbc-diff 捕获 + 兼容映射 + 捕获边界 + memory 选择）~~（2026-12-17，证据：`TravelAutoConfigurationTest` → `Tests run: 5, Failures: 0, Errors: 0, Skipped: 0`；连续多轮稳定）
- ~~写端点准入（令牌/回环/私网）~~（2026-12-18，证据：`TravelAccessGuardTest` 4/4；`TravelAccessInterceptor` 只拦非 GET/HEAD/OPTIONS，覆盖 `POST /clean` 与 `/captures/**`）
- ~~每日聚合端点 `GET /v2/travel/stats?days=30` 与合并版查看页数据源~~（2026-12-18，证据：`statsAggregatesByDayAndOperation` 通过；总数=四类之和、每日行齐全；前端 `TravelView` 用 `/stats` 驱动指标带与 30 天日历）

## 5. 任务：进行中

- 无。

## 6. 任务：未完成

- 权限与治理：写端点已有「令牌/回环/私网」准入（见 §2），但**用户级角色鉴权与操作审计**未实现；部署时仍需宿主网关或后续补 `@Permission(admin)`。
- 外部真实链路验收：MySQL/PG 源库与 Redis 实例下的完整链路（H2 运行期测试已覆盖装配、端点与 jdbc-diff 捕获）。
- 兼容端点运行期验证：`pages/datalake` 的 `HistoryView` 仍走 `/v2/delta-history/**`，旧模块已删、端点由本模块提供，需起宿主复核一次真实页面。

## 7. 上下文说明（大任务后必更新）

- 配置键：`plugin.travel.enabled`（缺省 true）、`plugin.travel.engine`（jdbc/memory/file/SPI 名）、`plugin.travel.url`（需连接实现）、`plugin.travel.file-dir`（engine=file）、`plugin.travel.shard-key`（DAY/MONTH/HOUR/NUMBER）、`plugin.travel.shard-size`、`plugin.travel.access-token`（写端点令牌）、`plugin.travel.allow-private-network`（未配令牌时是否放行私网，默认 true）、`plugin.travel.clean.{retention-days,max-count,triggers,interval-ms,limit}`。
- 触发器的 `interval-ms` 只被 scheduled/timewheel/threshold 读取；`query` 读 `min-interval-ms`，`on-write` 读 `every-n`，均可用配置串覆盖。
- 端点只读为主，唯一写端点是清理；SQL 只有计数表，事件分片表由引擎运行期建（`CREATE TABLE IF NOT EXISTS`）。
- 全局规则 §10：SPI 只指 `ServiceProvider`；本模块不登记 SPI 索引。
- 查看页在 `@pages/datalake` 的 `/datalake/travel`（`TravelView.vue`）：筛选/分页/详情/行版本/回滚预览/分片/清理/捕获状态，全部走 `/v2/travel/**`，回滚只预览不执行。
- 运行期测试不能用 `spring-boot-starter-test`（离线仓没有 Boot 4.x 制品），改用 `AnnotationConfigApplicationContext` 注册真实 H2 数据源 + `TravelAutoConfiguration`，直接调控制器方法；捕获实现随 `utils-support-travel-starter` 同 jar 提供（无需额外 test 依赖）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
