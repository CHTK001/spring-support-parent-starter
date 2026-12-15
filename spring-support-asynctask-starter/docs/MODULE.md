模块：spring-support-asynctask-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-asynctask-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：异步任务装配与任务分发端点：asynctask 主装配 + taskdistribution 分发配置（双域同模块，见 §2 端点行）。
- 依赖方向：上游以本模块四组自动配置为准（见装配入口）；下游：宿主按开关装配后获得 `/v2/asynctask` 与 `/v2/taskdistribution` 端点组。
- 边界：归属本模块的是任务执行装配与分发端点；存储 DDL 在本模块 `db/init/V2.0__init_all_asynctask.sql`，不归属业务规则本身（见 R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 5 类（实测）：`AsyncTaskAutoConfiguration`、`AsyncTaskBridgeConfiguration`、`AsyncTaskConfiguration`、`AsyncTaskMybatisConfiguration`、`TaskDistributionAutoConfiguration`。
- 协作契约（与相邻模块）：分发域独立开关 `plugin.taskdistribution.enabled`（缺省 true）与存储类型 `store-type`（file/db 分支）；asynctask 域开关经 `AsyncTaskProperties.PRE`（enabled/push.sse/store-type）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 5 处 ConditionalOnProperty） | 支持 | `plugin.asynctask.enabled`（类级，matchIfMissing）、`plugin.asynctask.push.sse`（同款 matchIfMissing）、`plugin.asynctask.store-type`（mybatis 分流，matchIfMissing）、`plugin.taskdistribution.enabled`（类级，matchIfMissing）、`plugin.taskdistribution.store-type`（memory/file/db 分流，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/asynctask,/stream,/v2/taskdistribution |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-asynctask-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：imports 5 行与双域配置类源码实测；`temp/module-quality-report.txt`）
- ~~任务派发页同进程复跑收口（29/31，业务全过）~~（2026-12-14，证据：`D:\ch\验收报告\02-监控\任务派发页生产级验收\任务派发页生产级验收.md` 同进程复跑收口节 + 同目录 `04-detail-drawer.png`/`10-deleted.png`/`result.json`，种子 `monitor-1797251844665-2`）
- ~~任务派发页筛选/关键词/暗色补测（34/35，业务全过）~~（2026-12-14，证据：同报告筛选/关键词/暗色补测节 + `04-filter-failed.png`/`05-keyword-empty.png`/`12-dark.png`/`13-deleted.png`/`result.json`，种子 `monitor-1797256843877-3`）
- ~~路径穿透全量误杀修复后复跑（34/35，业务全过）~~（2026-12-15，证据：同报告 2026-12-15 节 + 提交 `45e4f85c5`、热补备份 `*.bak-pathtraversal-20261214-234901`，种子 `monitor-1797264015027-1`）
- ~~任务派发页干净进程全过复跑（34/34）~~（2026-12-15，证据：同报告干净进程全过复跑节 + `result.json` 34/34，种子 `monitor-1797291687201-1`）
- ~~任务派发页测试复跑（34/35，业务全过）~~（2026-12-15，证据：同报告测试复跑节 + `result.json` 34/35，种子 `monitor-1797295694463-3`）

## 5. 任务：进行中

- 任务派发页增强配套（2026-12-15 开始）：管理员新建派发端点与执行器元信息、列表状态/筛选/排序参数、抽屉实时刷新所需端点；范围与前端任务页增强同批，下一步：控制器改动→部署→浏览器复验。

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`AsyncTaskAutoConfiguration`（`enabled` 缺省 true）、`AsyncTaskSseController`（`push.sse`，imports 外的端点类）、`TaskDistributionAutoConfiguration`（`plugin.taskdistribution.enabled` 缺省 true，`store-type` file/db 二选一装配）、`AsyncTaskProperties`/`TaskDistributionProperties`（双配置绑定）。
- 当前有效口径：两域开关独立，任一域关掉不影响另一域；`store-type=mybatis` 走 MyBatis 装配（`AsyncTaskMybatisConfiguration`），缺省按注解 `matchIfMissing` 口径（见各配置类）。
- 易踩坑：imports 共 5 行，漏任何一行对应子域静默不装配（Boot 对 imports 缺类只过滤不报错）；分发域配置类在 `taskdistribution.support.configuration` 包，扫包时勿按 asynctask 包名漏检。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 与 §7 四槽（证据：imports 5 行实测、`TaskDistributionAutoConfiguration` L60/L69/L82/L96、`AsyncTaskSseController` L46）。
