模块：spring-support-tshark-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-tshark-starter｜构建：pom.xml｜最后更新：2026-12-22

## 1. 模块说明

- 一句话定位：网络抓包完整业务：会话捕获、报文存储（SQLite）与检索端点（`/ms/monitor/tshark`）。
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /ms/monitor/tshark |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-tshark-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~六文件效率复核中的固定 Pattern/Formatter 复用~~（2026-12-22，证据：`TsharkCaptureService` 原文分段 1–600、601–1250、1251–1900、1901–2550、2551–3200、3201–3833 全文读取；方法内固定 Pattern 2→0、Formatter 3→0，按调用读取 FORMAT Locale；`mvn -o -f spring-support-tshark-starter/pom.xml compile -DskipTests -Dmaven.test.skip=true` BUILD SUCCESS / COMPILE_EXIT=0，重编译 1 文件；BOM=0/NOT_UTF8=0/FFFD=0；本模块测试未运行，非抓包运行时验收）
- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）

## 5. 任务：进行中

- 六文件效率复核的完整人工阅读证据补齐（2026-12-22）：此前请求区间覆盖全文，但返回内容存在截断；须按较小区间补读缺失内容，不能以请求行数证明全文审阅。§4 本轮完成项仅证明授权代码修改的编译/测试/编码验证，不代表六文件审阅整体完成。
- README 按源码完善（2026-12-15 开始）：补齐装配口径、捕获/会话/统计端点全集、保留与安装配置说明，与 `TsharkCaptureController` 及 retention/install 配置源码对齐；下一步：改 README 后回写 §4。
- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 六文件阅读证据更正（2026-12-22）：下文此前使用的“人工全文审阅”“全文读取”“连续全文阅读”表述不成立，应理解为“工具请求范围覆盖全文，已返回上下文的候选复核”；截断部分仍待补读。已验证的最小代码修改及编译、测试、编码结果不受影响，完整五维审阅任务仍在 §5，不能报告整体完成。
- 六文件人工全文审阅（2026-12-22，原文 1–3833；修改后 SHA256 前缀 `3BA6994FEAB8D9F3`；行号为改前）：分配：429/2859 行固定 Pattern、2108/3005/3008 行 Formatter 已复用，Matcher 不共享；1483 行逐包 new ObjectMapper、2816 行逐字节 substring 仅留候选。结构：2109 行 steps 可按 flow.size 预分配，1926 行去重集合顺序保留，均未改。重复计算：2020/2106 握手多次取 flags、3654 行每删一次全量重算文件大小，需人工评估不动。访问：现有 SQLite 上下文、头尾窗口、100/250 批更新与逐包写入原样保留。流水线：746 行丢弃用 readAllBytes、JSON 第二遍解析、1663 行批次副本均未改；错误/部分结果/资源关闭语义未获行为证据，不扩大优化。自动模式扫描只定位，人工阅读覆盖全文；无性能跑分结论。
- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
