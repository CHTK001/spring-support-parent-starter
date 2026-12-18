模块：spring-support-collect-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-collect-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：数据采集完整业务 starter：执行引擎、业务服务、Mapper/实体、控制器、通知与建表脚本随包携带（`CollectAutoConfiguration` javadoc）。
- 依赖方向：上游以本模块组件/Mapper 扫描与 `CollectProperties` 为准；下游：依赖即完整集成，`plugin.collect.enable=false` 可关（默认开）。
- 边界：归属本模块的是采集全套能力与排期适配登记；DDL 仍由 `plugin.datasource.script` 以 `classpath*:db/init/*.sql` 扫描（ONCE 语义），自动装配不重复承担 DDL（见 R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 3 类（实测）：`CollectAutoConfiguration`、`com.chua.starter.collectjob.CollectJobAutoConfiguration`、`CollectScheduleConfiguration`。
- 协作契约（与相邻模块）：排期适配先注册契约（collectjob 配置单列）；消费方可按 `BASE_PACKAGE`/`MAPPER_PACKAGE` 自行扫描，重复登记同一类为兼容跳过。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 10 处 ConditionalOnProperty，含总开关多处重申） | 支持 | `plugin.collect.enable`（总开关，matchIfMissing）、`plugin.collect.agent.enable`、`plugin.collect.ai.enable`、`plugin.collect.function.enable`、`plugin.collect.script.enable`、`plugin.collect.process.enable`、`plugin.collect.notify.enable`（子开关同款 matchIfMissing）、`plugin.collect.persistence.*`（存储分流）、`datalake.enabled`（无前缀、无 matchIfMissing，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/collect/alert-rule,/v2/collect/category,/v2/collect/datasource,/v2/collect/designer,/v2/collect/execution,/v2/collect/field,/v2/collect/… |
| SPI 提供（Spi 注解） | 支持 | 注解名：渠道名 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| （注解） | 渠道名 | 见源码 Spi 注解 渠道名 | spring-support-collect-starter | 支持 | 代码扫描 Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`CollectAutoConfiguration` javadoc 与 imports 3 行实测；`temp/module-quality-report.txt`）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`CollectAutoConfiguration`（组件+Mapper 扫描、默认开）、`CollectScheduleConfiguration` 与 `com.chua.starter.collectjob.CollectJobAutoConfiguration`（排期适配单列登记）、`CollectProperties`（`plugin.collect.*` 绑定）。
- 当前有效口径：`plugin.collect.enable=false` 关闭整模块（默认开，与 `CollectProperties` 一致）；落库通道默认按 `plugin.collect.persistence.type` 提供数据库落库（配置类 javadoc L68）。
- 易踩坑：DDL 不在本自动装配内，走 `plugin.datasource.script` 的 ONCE 扫描——已有库不补结构，空库才建；排期类在 `collectjob` 包，漏登记该行则排期静默失效而采集端点照常，排查先核 imports 三行齐全。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 与 §7 四槽（证据：`CollectAutoConfiguration.java` javadoc L22–42 与 imports 3 行实测）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
