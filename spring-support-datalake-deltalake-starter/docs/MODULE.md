模块：spring-support-datalake-deltalake-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-datalake-deltalake-starter｜构建：pom.xml｜最后更新：2026-12-16

## 1. 模块说明

- 一句话定位：Delta Lake 表格式读写与历史查询（`/v2/delta-history`）。
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `DeltaLakeHistoryAutoConfiguration`（单行，实测）；三方法同吃 `datalake.enabled=true` 门控（配置类 L52/L75/L109）。
- 协作契约（与相邻模块）：与数据湖主端点同开关（`datalake.enabled`，见 datalake 模块 §7）；端点前缀 `/v2/delta-history` 由 `DeltaHistoryController` 常量/注解驱动。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | datalake.enabled（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/delta-history（含 /range-page、/export、/shards） |
| 历史分页/导出/分片统计端点 | 支持 | `DeltaHistoryController#rangePage/exportCsv/shards`（2026-12-14）；utils 门户测试 5/5；194 部署后 `/range-page`、`/shards`、`/export`（8 列分隔）真实回读 |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-datalake-deltalake-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-15，证据：`DeltaLakeHistoryAutoConfiguration` 源码与 imports 单行实测；`temp/module-quality-report.txt`）
- ~~历史分页/导出与分片统计端点（/range-page、/export、/shards）~~（2026-12-14，证据：`mvn -o -q compile` EXIT=0；utils `DeltaHistoryStoreTest` 5/5）

## 5. 任务：进行中

- README 按源码完善（2026-12-15 开始）：补齐零配置口径、端点全集、Bean/开关与 SPI 矩阵，与 `DeltaLakeHistoryAutoConfiguration`/`DeltaHistoryController` 源码对齐；下一步：改 README 后回写 §4。
- 增强端点浏览器真点复验（2026-12-14 开始，阻塞：18196 已就绪且 `/range-page`、`/export`、`/shards` 接口复验通过，但 9222 新页登录截图全白未挂载、9223 已回收；下一步：登录态通道稳定后在共享 8848 点分页/导出/分片并回读）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`DeltaLakeHistoryAutoConfiguration`（imports 单行，三处同门控）、`DeltaHistoryController`（`/v2/delta-history` + `/range-page`、`/export`、`/shards`，§2/§4 已有真实回读结论）。
- 当前有效口径：未开 `datalake.enabled` 时历史端点整体不装配（与数据湖主模块同开关）；本模块只读历史存储、**不监听端口**，缺省关闭不涉及暴露面，仅表示不装配历史端点。§4 分页/导出/分片结论保持（真实回读证据在 §2），§5 浏览器真点仍阻塞于登录通道。
- 易踩坑：与 datalake 主模块共用同一开关名，排查 404 先核两模块是否同开；端点路径写死在控制器注解，改名须同步前端调用与 §2 行。
- 最近一次大任务结论：2026-12-15 质量审计补齐 §1 装配行与 §7 四槽（证据：配置类 L52/L75/L109 与 imports 单行实测；§5 未动）。
