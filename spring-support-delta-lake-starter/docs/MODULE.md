模块：spring-support-delta-lake-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-delta-lake-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：Delta Lake 表格式读写与历史查询（`/v2/delta-history`）。
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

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
| 本模块无 SPI 提供与消费 | - | - | spring-support-delta-lake-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~历史分页/导出与分片统计端点（/range-page、/export、/shards）~~（2026-12-14，证据：`mvn -o -q compile` EXIT=0；utils `DeltaHistoryStoreTest` 5/5）

## 5. 任务：进行中

- 增强端点浏览器真点复验（2026-12-14 开始，阻塞：18196 已就绪且 `/range-page`、`/export`、`/shards` 接口复验通过，但 9222 新页登录截图全白未挂载、9223 已回收；下一步：登录态通道稳定后在共享 8848 点分页/导出/分片并回读）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
