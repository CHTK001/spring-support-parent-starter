模块：spring-support-docker-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-docker-starter｜构建：pom.xml｜最后更新：2026-12-22

## 1. 模块说明

- 一句话定位：Docker 管理：容器、镜像、网络、卷、模板与 SSE 执行回显；主机上下文经短时加密令牌携带。
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /ms/server/docker/{hostId},/ms/server/docker,/ms/server/docker/templates |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-docker-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~六文件效率复核中的 Docker CLI 日期格式复用~~（2026-12-22，证据：DockerEngineClient 原文 1–558 全文读取；方法内固定 Formatter 1→0，每调用仍取当前 FORMAT Locale 与 ZoneId.systemDefault()；`mvn -o -f spring-support-docker-starter/pom.xml compile -DskipTests -Dmaven.test.skip=true` BUILD SUCCESS / COMPILE_EXIT=0，重编译 1 文件；BOM=0/NOT_UTF8=0/FFFD=0；本模块测试未运行，未访问 Docker 服务）
- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）

## 5. 任务：进行中

- 六文件效率复核的完整人工阅读证据补齐（2026-12-22）：此前请求区间覆盖全文，但返回内容存在截断；须按较小区间补读缺失内容，不能以请求行数证明全文审阅。§4 本轮完成项仅证明授权代码修改的编译/测试/编码验证，不代表六文件审阅整体完成。
- README 按源码完善（2026-12-15 开始）：补齐零门控装配口径、端点全集、主机令牌配置与 SSE/执行回显说明，与三个控制器及 `DockerHostContextProperties` 源码对齐；下一步：改 README 后回写 §4。
- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 六文件阅读证据更正（2026-12-22）：下文此前使用的“人工全文审阅”“全文读取”“连续全文阅读”表述不成立，应理解为“工具请求范围覆盖全文，已返回上下文的候选复核”；截断部分仍待补读。已验证的最小代码修改及编译、测试、编码结果不受影响，完整五维审阅任务仍在 §5，不能报告整体完成。
- 六文件人工全文审阅（2026-12-22，原文 1–558，修改后 SHA256 前缀 `7470F127329F8ED4`；行号为改前）：分配：390 行 Formatter 结构共享，405 行单位数组及534行帧头数组仅列候选；结构：58/117/149/167 行列表容量可由 JSON 节点推算，未改；重复计算：121 行 replaceFirst、请求超时 Duration 创建未改；访问：BufferedInputStream 与批量 read 维持，日志98行/错误333行整读只记录上限问题；流水线：Demux 状态机与输入流归属不变，不能借日期优化改 EOF/错误行为。FORMAT Locale、systemDefault 时区均逐调用读取，CST 文案原样保留。自动文本扫描只定位，无网络或跑分验证。
- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
