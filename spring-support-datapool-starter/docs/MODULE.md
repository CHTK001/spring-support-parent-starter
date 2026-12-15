模块：spring-support-datapool-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-datapool-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：数据源中心：台账 CRUD/探测/连接构建与 MyBatis-Plus 映射，独立于监控模块供多系统复用（`DatapoolAutoConfiguration` javadoc）。
- 依赖方向：上游以本模块组件/Mapper 扫描与 `DatapoolProperties` 为准；下游：监控、采集等宿主依赖后获得 `datasource` 服务信息标识与台账能力。
- 边界：归属本模块的是数据源台账与运行时管理（§2 端点组）；不归属监控业务本身（见 R1/R2，monitor 只装配）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `DatapoolAutoConfiguration`（单行，实测）；`@ComponentScan(datapool.support)` + `@MapperScan(...support.mapper)` + `@EnableScheduling`。
- 协作契约（与相邻模块）：服务信息贡献者单 Bean `datapoolServiceInfoContributor` 登记 `datasource` 标志（含连接 TTL 读数）；SPI 提供见 §3（loader/cdc/connector 三索引）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /ms/monitor,/ms/datasource/database-backup,/stream,/ms/datasource/metric,/ms/datasource/oper-log,/ms/datasource/tunnel,/ms/monitor/db,struct… |
| SPI 提供（索引文件 loader×2、cdc×2、connector×5) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| loader | mysql | MysqlCsvLoader | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.datasync.loader |
| loader | postgresql | PostgresqlCsvLoader | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.datasync.loader |
| cdc | datasource-mysql | MysqlCdcCapabilityProbe | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.cdc |
| cdc | datasource-postgresql | PostgresqlCdcCapabilityProbe | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.cdc |
| connector | datasource-app | AppDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |
| connector | datasource-calcite | CalciteDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |
| connector | datasource-file | FileDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |
| connector | datasource-jdbc | JdbcDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |
| connector | datasource-socket | SocketDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |

## 4. 任务：已完成

- ~~备份中心全面增强后端（按表重试 / 计划台账与调度 / 保留可配 / 自动校验回写 / 恢复建库与语句预览）~~（2026-12-15，证据：定向编译 EXIT=0；新 jar SHA `9E85E038…` 已备好待独占窗口部署，当前 194 lib 被别会话同批覆盖为 `6DD35AF4…`，`/plans` 与 `/restore/preview` 直连回 404 系旧 jar 未换新所致）
- ~~备份中心统计扩展（近7日成功率 / 失败Top数据源 / 平均耗时，仍走 `/history/stats` 同范围聚合）~~（2026-12-15，证据：194 直连验证 weekTotal=2、failureTop=[monitordb:2]、avgDurationMs=3196，jar SHA `3A1C6B1F…` 已整批部署；浏览器下钻待窗口）
- ~~备份中心增强后端（历史服务端状态/范围/内容筛选与排序、统计端点、操作人落库与 V3.7 增列）~~（2026-12-14，证据：`mvn -o -pl spring-support-datapool-starter -am compile` EXIT=0，源文件 BOM=0/FFFD=0；浏览器复验待共享窗口）
- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`DatapoolAutoConfiguration` 全文与 imports 单行实测；`temp/module-quality-report.txt`）
- ~~文件表只读分支生产验收收口~~（2026-12-14，证据：`DbConsoleController` file 五端点真实链路 15/15 与浏览器真点，报告 `03-数据中心\文件表生产级验收\文件表生产级验收.md`；`filetable-prod-users` id=82 与复验 `filetable-prod2-users` id=83 已删除回读不存在；本地六格式探针全过，8082 宿主侧逐格式链路待后端恢复；复验后半程未稳定水合项见前端包 §6）
- ~~文件表多格式实测（8082 宿主侧）~~（2026-12-14，证据：补 `utils-support-excel-starter`/`utils-support-dbf-starter`/`javadbf` 到 8082 lib 后六格式经五端点全通，id 90–95 均已删回读，报告 `03-数据中心\文件表生产级验收\` 下 `formats-8082-output.txt`；8848 后半程仍在前端包 §5）
- ~~依赖瘦身：mongodb 驱动版本上提 parent 根 POM~~（2026-12-14，证据：5.13.0 inline 删除、5.15.0 由 spring-support-parent-starter dependencyManagement 单源托管；`mvn -o -llr clean compile` EXIT=0；debezium connector 版本缺失为本地仓 utils-support-debezium-starter 旧 POM 失效，与本次无关）
- ~~P3C 逐文件深度审查修复 PostgresqlCsvLoader 裸构造器实例化~~（2026-12-14，证据：CopyManager 构造改为 `ReflectUtils.newInstance`，`copyIn` 目标异常解包与驱动缺失显式异常不变；编码 BOM=0/UTF8=OK/FFFD=0；单文件影子编译 `javac` EXIT=0 后整模块 `mvn compile` 已于 23:49 真落盘 class，退出码以命令回传为准）

## 5. 任务：进行中

- 备份中心增强浏览器复验（2026-12-14 开始；代码已落：服务端筛选/排序/统计、操作人、前端统计带与批量动作；阻塞：共享 8848/8082 间歇不可达，下一步：稳定窗口内真点搜索/导出/调度/配置/工具并截图）
- ~~文件表管理台门控收口（后端）~~（2026-12-15，证据：`mvn -o -pl spring-support-datapool-starter -DskipTests compile` BUILD SUCCESS；802 最终补丁整包替换 8082 业务口 200，`filetable-gate-accept.cjs` 21/21 全过（CSV 只读导出 rowCount=5 + 12 类写操作可读拒绝 + 数据不变 + 删源回读），见 `03-数据中心\文件表生产级验收\gate-backend-output.txt`；前端门控与浏览器验收仍在下条）
- MySQL 官方例子全 Engine 实测（管理台复验，2026-12-14 开始；范围：employees 示例库经 datapool 管理台五端点对 JDBC/file 的只读链路复验；本地 Engine 探针已 44/44 落 `03-数据中心\文件表生产级验收\文件表生产级验收.md`「MySQL 官方例子全 Engine 实测」章节；阻塞：8082 间歇不可达）

## 6. 任务：未完成

- 备份中心全面增强的整组部署与浏览器复验（原因：194 lib 同目录被别会话同批覆盖、8082 实际 classpath 不带 upgrade 目录，前端构建又被别会话模板语法错误挡住；前置：目录独占窗口整组替换新 jar 并重启宿主，直连验证 `/plans`、`/config/retention`、`/restore/preview` 后再逐控件截图）
- 备份中心增强的浏览器复验（原因：共享 8848/8082 间歇不可达，未在同一窗口拿到搜索/导出/调度切换/配置/工具终态；前置：后端稳定 200 后逐控件断言请求+界面+业务状态并截图）
- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`DatapoolAutoConfiguration`（imports 单行；全包组件+Mapper 扫描）、`DatapoolProperties`（`enabled`/连接 TTL）、§4 已落的备份中心与文件表五端点（`DbConsoleController`）。
- 当前有效口径：无 `@ConditionalOnProperty` 总开关行，随宿主装配生效（§2 原扫描行属实）；服务信息标志读 `properties.isEnabled()` 与 TTL 配置，改名需同步前端开关表。
- 易踩坑：`@EnableScheduling` 在本配置内开启，引入即带定时副作用（R5，宿主评估）；新建子包组件须在本包扫描范围内存放，包外类静默漏装配。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 与 §7 四槽（证据：`DatapoolAutoConfiguration.java` 全文 39 行与 imports 单行实测；§5 备份/文件表复验未动）。
