模块：spring-support-dispatcher-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-dispatcher-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 3 处 ConditionalOnProperty） | 支持 | `plugin.queue.enable`（类级主装配，`matchIfMissing=true` 缺省开启；socket 分发同键亦带 matchIfMissing）、`plugin.queue.dead-letter.enable`（死信类级，缺省关闭）、`plugin.queue.audit.enabled`（审计 Bean 级，缺省关闭，详见模块 README 开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-dispatcher-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~模块级总开关缺省开启：`plugin.queue.enable` 改 `matchIfMissing=true` + 属性默认 `true`（死信 `dead-letter.enable` 与审计 `audit.enabled` 仍缺省关闭）~~（2026-12-16，证据：compile EXIT=0、两宿主日志 `[Queue] 实例 local/chronicle-queue` 正常装配）

- ~~默认开改造：`DeadLetterAutoConfiguration` 与 `DeadLetterProperties.enable` 改为缺省开启（matchIfMissing=true + 属性默认 true），死信存储按 SPI 名解析失败回落内存~~（2026-12-16，证据：注解与属性同步改动；`mvn -o -q -pl spring-support-dispatcher-starter compile` EXIT=0；README/Q1/Q2/§5.2/能力矩阵与根 README §5.4 同步；编码 BOM=0/FFFD=0）

- ~~README 开关口径纠错：`plugin.queue.enable` 缺省开（matchIfMissing=true + 属性默认 true），`type` 实现缺失回落内存分发器~~（2026-12-16，证据：`QueueAutoConfiguration` 类级注解 L58、`createTemplate` L133-147 回退链、`QueueProperties.enable=true`；README §5.1/§6/Q1/Q2 与根 README §5.4 同步；编码 BOM=0/FFFD=0）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
