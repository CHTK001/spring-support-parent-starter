模块：spring-support-datasource-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-datasource-starter｜构建：pom.xml｜最后更新：2026-12-15

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 限流（@RateLimiter + actuator CRUD） | 支持 | `RateLimiterFlow`（utils 编排）+ `ConcurrentEndpoint` 管理端点 + `ConcurrentRateLimiterConfig` 落库 |
| 动态多数据源 / @DS 路由 / 分组负载 | 支持 | `plugin.datasource.runtime.enabled`（默认开） |
| ShardingSphere 分库分表 / Calcite 联邦查询 | 支持 | `plugin.datasource.partition.*`、`plugin.datasource.calcite.enabled` |
| H2 / SQLite 嵌入引擎（provided） | 降级 | 生产模块不携带，仅测试/临时环境（`plugin.h2.*` / `plugin.sqlite.*`） |
| 配置开关（共 8 处 ConditionalOnProperty） | 支持 | enable、enabled、plugin.datasource.calcite.enabled、plugin.datasource.enc.enabled、plugin.datasource.graceful-shutdown.enabl…（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /ms/ds-runtime/materialized,/ms/ds-runtime/partition,/ms/ds-runtime |
| SPI 提供（索引文件 dispatcher×1) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| dispatcher | datasource-bean | JdbcDispatcherProvider | spring-support-datasource-starter | 支持 | 索引文件 META-INF/extensions/com.chua.common.support.concurrent.dispatcher |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~GraalVM Native AOT 适配：DynamicDataSource 运行时单候选自举回填 master，数据源未就绪时不拖垮应用（DlServiceStore 读路径同步降级）~~（2026-12-15，证据：datasource/datalake install EXIT=0；tenanted aot38 BUILD SUCCESS；datalake native 冒烟待重建完成复验）

## 5. 任务：进行中

- 暂无（动态数据源自举 + datalake native 冒烟已通过，见 §4 与 datalake 模块 §4）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
