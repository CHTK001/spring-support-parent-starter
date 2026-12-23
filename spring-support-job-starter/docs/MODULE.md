模块：spring-support-job-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-job-starter｜构建：pom.xml｜最后更新：2026-12-22

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 4 处 ConditionalOnProperty，另含 role/cluster.resolver 分流） | 支持 | `plugin.job.enable`（类级，matchIfMissing）、`plugin.job.manage.enable`（无 matchIfMissing + Servlet Web 双条件）、`plugin.job.role`（SINGLE 缺省分流）、`plugin.job.cluster.resolver=redis`（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /v2/job |
| SPI 提供（索引文件 cache×0、cluster×0、dispatch×0、glue×0、log×0、log×0) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

> 状态按「已注册且实现可解析」判定；端到端验收见 §2 与 §4。

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| JobScanCache | none / noop / off | com.chua.starter.job.mybatis.cache.NoopScanCache | spring-support-job-starter | 支持（已注册） | 索引 META-INF/extensions/com.chua.starter.job.mybatis.cache.JobScanCache |
| JobScanCache | memory / ttl | com.chua.starter.job.mybatis.cache.ScanCache | spring-support-job-starter | 支持（已注册） | 同上索引 |
| LeaderElectionResolver | in-memory | com.chua.starter.job.support.cluster.InMemoryLeaderElectionResolver | spring-support-job-starter | 支持（已注册） | 索引 META-INF/extensions/com.chua.starter.job.support.cluster.LeaderElectionResolver |
| LeaderElectionResolver | mysql / mybatis | com.chua.starter.job.mybatis.store.MysqlLeaderElectionResolver | spring-support-job-starter | 支持（已注册） | 同上索引 |
| LeaderElectionResolver | redis | com.chua.starter.job.redis.RedisLeaderElectionResolver | spring-support-job-starter | 支持（已注册） | 同上索引 |
| JobRepository | in-memory / memory | com.chua.starter.job.support.dispatch.InMemoryJobRepository | spring-support-job-starter | 支持（已注册） | 索引 META-INF/extensions/com.chua.starter.job.support.dispatch.JobRepository |
| GlueSynthesizer | java | com.chua.starter.job.support.glue.JavaGlueSynthesizer | spring-support-job-starter | 支持（已注册） | 索引 META-INF/extensions/com.chua.starter.job.support.glue.GlueSynthesizer |
| GlueSynthesizer | default / plain / passthrough | com.chua.starter.job.support.glue.PassThroughGlueSynthesizer | spring-support-job-starter | 支持（已注册） | 同上索引 |
| JobLogRepository | none / noop | com.chua.starter.job.support.log.NoopJobLogRepository | spring-support-job-starter | 支持（已注册） | 索引 META-INF/extensions/com.chua.starter.job.support.log.JobLogRepository |
| JobLogSink | stdout / console | com.chua.starter.job.support.log.StdoutJobLogSink | spring-support-job-starter | 支持（已注册） | 索引 META-INF/extensions/com.chua.starter.job.support.log.JobLogSink |
| JobLogSink | file | com.chua.starter.job.support.log.FileJobLogSink | spring-support-job-starter | 支持（已注册） | 同上索引 |



## 4. 任务：已完成

- ~~可插拔调度引擎基座（契约 + local 实现 + engine 配置 + SINGLE 组 4 Bean 引擎条件）~~（2026-12-22，证据：`JobEngine`/`JobEngineCapabilities`/`JobExecutionMode`/`LocalJobEngine`；`JobProperties.engine` 缺省 local；`JobAutoConfiguration` 启动校验与 `jobSingle*` 4 Bean 的 `engine=local` 条件；`mvn -o -q -pl spring-support-job-starter compile -DskipTests` EXIT=0）
- ~~@Job 定义同步到外部引擎（含缺失分组继承 cluster.group）~~（2026-12-23，证据：`JobAnnotationScanner#afterSingletonsInstantiated` 在外部引擎时按 `JobSpec` 调 `engine.declare`；`JobAutoConfiguration#jobAnnotationScanner` 注入 `JobProperties`；编译 EXIT=0）

- ~~为主机 NTP 作业提供调度契约接线~~（2026-12-22，证据：common-server 通过 `JobOperator` 登记 `server.ntp.sync`；本模块未新增业务规则；NTP 门户影子测试 `2/2` 通过）

- ~~默认开改造：`plugin.job.manage.enable` 治理端点改为缺省开启（Bean 条件 matchIfMissing=true + 属性默认 true），仍限 Servlet Web + 管理员权限~~（2026-12-16，证据：`JobAutoConfiguration` 两处注解、`JobProperties.ManageConfig.enable=true`；`mvn -o -q -pl spring-support-job-starter compile` EXIT=0；README 6 处口径同步；编码 BOM=0/FFFD=0）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~P3C 逐文件深度审查分类 JobObjectContext 日志拼接命中~~（2026-12-14，证据：`JobObjectContext.log:215` 为动态 format 门面传参，第一占位符已参数化，非直拼日志，保持不改；见全仓 P3C 报告五次增量续查复扫）

## 5. 任务：进行中

- 调度增强后端契约（2026-12-15 开始）：运行态出参补 taskType、日志按触发方式过滤、治理触发放行派发任务（NONE+停用）与一次性免登记派发（临时键 once-* + 5 分钟幂等，临时行触发后删除）已落并整包部署 194（备份 `spring-support-job-starter-4.0.0.51.jar.bak-20261215-once`，双端 SHA256 `6387b376…` 一致，8082 已就绪）；浏览器真链路待稳定登录态。

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）
- SKIPPED 丢单记录落库复查（原因：`JobGovernanceService:674` 待验证日志是否真落库；前置：隔离节点按 `executeCode=SKIPPED` 复查）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：
- 最近一次大任务结论：
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
