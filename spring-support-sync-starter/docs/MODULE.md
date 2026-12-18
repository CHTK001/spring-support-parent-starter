模块：spring-support-sync-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-sync-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 2 处 ConditionalOnProperty） | 支持 | plugin.sync.data-sync.enabled、plugin.sync.datasync.enabled（详见模块 README 开关表） |
| SPI 提供（索引文件 server×0、sync×0) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

> 状态按「已注册且实现可解析」判定；端到端验收见 §2 与 §4。

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| SyncServer | http | com.chua.common.support.network.sync.impl.HttpSyncServer | spring-support-sync-starter | 支持（已注册） | 索引 META-INF/extensions/com.chua.common.support.network.server.SyncServer |
| SyncServer | websocket | com.chua.common.support.network.sync.impl.WebSocketSyncServer | spring-support-sync-starter | 支持（已注册） | 同上索引 |
| SyncClient | http | com.chua.common.support.network.sync.impl.HttpSyncClient | spring-support-sync-starter | 支持（已注册） | 索引 META-INF/extensions/com.chua.common.support.network.sync.SyncClient |
| SyncClient | websocket | com.chua.common.support.network.sync.impl.WebSocketSyncClient | spring-support-sync-starter | 支持（已注册） | 同上索引 |



## 4. 任务：已完成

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
