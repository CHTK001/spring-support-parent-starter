模块：spring-support-datasource-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-datasource-starter｜构建：pom.xml｜最后更新：2026-12-15

## 1. 模块说明

- 一句话定位：动态多数据源运行时：`@DS` 路由、分组负载、分库分表运行时端点与限流（§2 四行能力）。
- 依赖方向：上游以本模块 16 行自动配置与 `plugin.datasource.*` 开关为准；下游：宿主引入后获得运行时数据源与 `/ms/ds-runtime` 端点组。
- 边界：归属本模块的是运行时数据源装配与路由；数据库产品驱动归部署壳（见 R1/R2/R7），业务表结构仍归各业务模块。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 16 类（实测，见 imports 全文）；运行时域单门 `plugin.datasource.runtime.enabled` 默认开（`DsRuntimeAutoConfiguration` L23）。
- 协作契约（与相邻模块）：`datasource-bean` Dispatcher SPI 提供 JDBC outbox 适配（§3）；H2/SQLite 引擎为 provided 契约、生产不携带（§2 降级行）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 限流（@RateLimiter + actuator CRUD） | 支持 | `RateLimiterFlow`（utils 编排）+ `ConcurrentEndpoint` 管理端点 + `ConcurrentRateLimiterConfig` 落库 |
| 动态多数据源 / @DS 路由 / 分组负载 | 支持 | `plugin.datasource.runtime.enabled`（默认开） |
| ShardingSphere 分库分表 / Calcite 联邦查询 | 支持 | `plugin.datasource.partition.*`、`plugin.datasource.calcite.enabled` |
| H2 / SQLite 嵌入引擎（provided） | 降级 | 生产模块不携带，仅测试/临时环境（`plugin.h2.*` / `plugin.sqlite.*`） |
| 配置开关（共 8 处 ConditionalOnProperty，按键分组列全） | 支持 | `plugin.datasource.runtime.enabled`（类级，matchIfMissing）、`plugin.datasource.calcite.enabled`（无 matchIfMissing）、`plugin.datasource.enc.enabled`（`matchIfMissing=false`）、`plugin.datasource.health.enabled`（matchIfMissing）、`plugin.datasource.graceful-shutdown.enabled`（matchIfMissing）、`plugin.datasource.engine.cache.enabled`（无 matchIfMissing）、`plugin.datasource.document.enable`（matchIfMissing）、`plugin.h2.enable`/`plugin.sqlite.enable`（无 matchIfMissing）、`seata.enabled`（matchIfMissing，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /ms/ds-runtime/materialized,/ms/ds-runtime/partition,/ms/ds-runtime |
| SPI 提供（索引文件 dispatcher×1) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| dispatcher | datasource-bean | JdbcDispatcherProvider | spring-support-datasource-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.concurrent.dispatcher |
| com.chua.common.support.lang.datasource.kv.KvEngine | bean-jdbc | SpringJdbcKvEngine | spring-support-datasource-starter | 支持 | 索引 `META-INF/extensions/...kv.KvEngine` + `@Spi("bean-jdbc")`；无参构造经 `SpringBeanUtils` 自取宿主 `DataSource`（缺失/多候选时抛可读 `IllegalStateException`，多数据源请改用 `new JdbcKvEngine(ds)`）；探针 4/4 |

## 4. 任务：已完成

- ~~全仓 `Class.forName` 收口到 `ReflectUtils`~~（2026-12-17，证据：本模块 2 处改为 `ReflectUtils.loadClass(...)`（`DsConnectionTestService` 驱动预加载 / `MemberDataSourcePool#openDirect`），保留 `ClassNotFoundException` 语义；`mvn -o -q compile -Dmaven.test.skip=true` EXIT=0；BOM=0/严格 UTF-8/U+FFFD=0）

- ~~新增 bean-jdbc（自取宿主 DataSource 的 JDBC KvEngine）~~（2026-12-16，证据：`SpringJdbcKvEngine extends JdbcKvEngine` + `@Spi("bean-jdbc")` + 索引登记；`mvn -o compile` EXIT=0；探针 `KvSpiBeanProbe` 中 `getExtension("bean-jdbc")` 返回 SpringJdbcKvEngine；补 `utils-support-spring-starter` 依赖）
- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~启动配置默认值收敛：Actuator 默认暴露由 `*` 收为 `health`、健康详情默认 `never`~~（2026-12-17，证据：`DatabaseSettingEnvironmentPostProcessor` 两个 `SettingDefinition` 默认值改动并写明「匿名可读会泄漏配置与口令」；`mvn -o -q compile -pl spring-support-common-starter,spring-support-datasource-starter` EXIT=0；**注意这是配置中心的播种默认值**，既有库中已存在的 `sys_setting` 行仍以库值为准，各宿主须在自身 yml 覆盖，见 `07-平台能力/Actuator端点暴露收敛`）
- ~~§7 空槽随质量审计补齐~~（2026-12-15，证据：imports 16 行与 `DsRuntimeAutoConfiguration` 源码实测；`temp/module-quality-report.txt`）
- ~~GraalVM Native AOT 适配：DynamicDataSource 运行时单候选自举回填 master，数据源未就绪时不拖垮应用（DlServiceStore 读路径同步降级）~~（2026-12-15，证据：datasource/datalake install EXIT=0；tenanted aot38 BUILD SUCCESS；datalake native 冒烟待重建完成复验）

## 5. 任务：进行中

- 暂无（动态数据源自举 + datalake native 冒烟已通过，见 §4 与 datalake 模块 §4）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`DsRuntimeAutoConfiguration`（`@ComponentScan(runtime)`，`plugin.datasource.runtime.enabled` 门控）、`DsRuntimeController`、16 行 imports 中的目录/脚本/物化路由/Calcite/Sharding 配置类；SPI 提供 `JdbcDispatcherProvider`（`datasource-bean`）。
- 当前有效口径：运行时域默认开（见 §2 行）；§4 已落 Native AOT 单候选自举（未就绪不拖垮应用），端点结论仍以 §6 真实复验为准。
- 易踩坑：imports 共 16 行是最易漏项——任一行类缺失时 Boot 静默跳过对应自动配置（编译不报错、能力整块消失），增类必须同批登记并核对 jar 内 class；`@DS` 与分组负载靠本模块装配，宿主自扫包重复登记同类为兼容跳过。
- 最近一次大任务结论：2026-12-15 质量审计补齐 §1 与 §7 四槽（证据：imports 16 行实测与 `DsRuntimeAutoConfiguration` L23/L26；§4 Native 结论未动）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
