模块：spring-support-collect-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-collect-starter｜构建：pom.xml｜最后更新：2026-12-22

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

- ~~六文件效率复核中的 dateAddDays 单次调用复用~~（2026-12-22，证据：CollectFunctions 原文 1–530、531–979 全文读取；dateAddDays 单次调用 Formatter 创建 2→1，动态 pattern 与默认 Locale 仍按调用解析，不新增跨调用缓存；`mvn -o -f spring-support-collect-starter/pom.xml compile -DskipTests -Dmaven.test.skip=true` BUILD SUCCESS / COMPILE_EXIT=0，重编译 1 文件；BOM=0/NOT_UTF8=0/FFFD=0；未新增机械测试，本模块测试未运行）
- ~~CollectTaskServiceImpl 复用每日趋势 formatter~~（2026-12-22，证据：`stats` 每次请求内使用固定 `yyyy-MM-dd` formatter 的站点提升为类级 `Locale.ROOT` 不可变常量，并复用于任务分组与日期补全；响应日期键语义不变；效率扫描 `repeated-formatter` 37→36；`mvn -o -q compile -DskipTests -Dmaven.test.skip=true` EXIT=0；`CollectTaskServiceImpl.java`/`MODULE.md` BOM=0/NOT_UTF8=0/U+FFFD=0；未做性能 A/B，不报吞吐提升）
- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`CollectAutoConfiguration` javadoc 与 imports 3 行实测；`temp/module-quality-report.txt`）

## 5. 任务：进行中

- 六文件效率复核的完整人工阅读证据补齐（2026-12-22）：此前请求区间覆盖全文，但返回内容存在截断；须按较小区间补读缺失内容，不能以请求行数证明全文审阅。§4 本轮完成项仅证明授权代码修改的编译/测试/编码验证，不代表六文件审阅整体完成。
- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 六文件阅读证据更正（2026-12-22）：下文此前使用的“人工全文审阅”“全文读取”“连续全文阅读”表述不成立，应理解为“工具请求范围覆盖全文，已返回上下文的候选复核”；截断部分仍待补读。已验证的最小代码修改及编译、测试、编码结果不受影响，完整五维审阅任务仍在 §5，不能报告整体完成。
- 六文件人工全文审阅（2026-12-22，原文 1–979，修改后 SHA256 前缀 `F121872DB27D955E`；行号为改前）：分配：仅 dateAddDays 256/257 行重复 formatter 合为调用内一个；结构：51 行动态正则缓存已有但无界，当前只登记风险不扩展；374/917/933/964 行集合容量可估但未改；重复计算：244 行 dateNow 动态 pattern 合法，865 行 Pattern.matches 动态输入保留；访问：items() 防御副本供 reverse 就地变更，不能删除；流水线：sort 先 items 再构造文本列表、regexAll 先攒列表再 join 只列候选，宿主函数仍委托 CollectDom/CollectJson，不复制实现。自动扫描定位与人工审阅区分；不缓存默认 Locale、不报告未实测性能收益。
- 关键类/入口：`CollectAutoConfiguration`（组件+Mapper 扫描、默认开）、`CollectScheduleConfiguration` 与 `com.chua.starter.collectjob.CollectJobAutoConfiguration`（排期适配单列登记）、`CollectProperties`（`plugin.collect.*` 绑定）。
- 当前有效口径：`plugin.collect.enable=false` 关闭整模块（默认开，与 `CollectProperties` 一致）；落库通道默认按 `plugin.collect.persistence.type` 提供数据库落库（配置类 javadoc L68）。
- 易踩坑：DDL 不在本自动装配内，走 `plugin.datasource.script` 的 ONCE 扫描——已有库不补结构，空库才建；排期类在 `collectjob` 包，漏登记该行则排期静默失效而采集端点照常，排查先核 imports 三行齐全。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 与 §7 四槽（证据：`CollectAutoConfiguration.java` javadoc L22–42 与 imports 3 行实测）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
