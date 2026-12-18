模块：spring-support-ai-training-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-ai-training-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：AI 训练任务装配与端点：`TrainAutoConfiguration` 总装配 + `/v2/train` 控制器（类名以源码为准）。
- 依赖方向：上游以本模块自动配置与配置绑定为准（见 §2 开关行）；下游：宿主开启 `plugin.ai.training.enabled`（缺省 true）后获得训练端点。
- 边界：归属本模块的是训练装配与 `/v2/train` 端点；不归属模型推理与渠道业务（见规则.md R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `com.chua.starter.ai.training.support.config.TrainAutoConfiguration`（单行，实测）。
- 协作契约（与相邻模块）：前端/宿主经 `/v2/train` 调用；开关 `plugin.ai.training.enabled` 默认 true（`TrainAutoConfiguration` L28 注解原文）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | plugin.ai.training.enabled（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/train |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-ai-training-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`TrainAutoConfiguration`/`TrainController` 源码与 imports 单行实测；`temp/module-quality-report.txt`）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`TrainAutoConfiguration`（imports 单行登记）、`TrainController`（`@RestController @RequestMapping("/v2/train")`）、`TrainProperties`（总开关注释指向 `plugin.ai.training`）。
- 当前有效口径：`plugin.ai.training.enabled` 缺省 true（`havingValue="true", matchIfMissing=true`），置 false 整模块不装配。
- 易踩坑：本模块 `META-INF/services/com.chua.starter.ai.training.support.spi.TrainProvider` 为 JDK SPI 索引，与本仓 `ServiceProvider` 口径不同，盘点 SPI 时勿混计；改名 imports 类须同步更新登记行（写错类名 Boot 静默跳过）。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 与 §7 四槽（证据：`TrainAutoConfiguration.java` L28、`TrainController.java` L42-43、imports 单行实测）；其余同类空槽逐模块同法补。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
