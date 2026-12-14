模块：spring-support-datalake-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-datalake-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 2 处 ConditionalOnProperty） | 支持 | 、datalake.enabled（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/datalake,/stream |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-datalake-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~订阅区间回放与主动计数口径核对（后端 `replay(from,to)` 已具备参数；服务层已聚合 `received/delivered/eventTotal`）~~（2026-12-14，证据：`DlServiceController#replaySubscriber`、`DlServiceRuntime#snapshot`；前端区间弹窗已接）

## 5. 任务：进行中

- 增强前端真点复验（2026-12-14 开始，阻塞：后端新端点已部署但 CSV 修复后 18196 未再就绪（无监听）、192.168.200.200 Docker 0 容器；下一步：恢复就绪后在共享 8848 真点区间回放、服务卡计数并回读位点）

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
