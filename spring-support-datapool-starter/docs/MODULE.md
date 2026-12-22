模块：spring-support-datapool-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-datapool-starter｜构建：pom.xml｜最后更新：2026-12-22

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
| 数据库客户端工具官方来源与下载任务 | 支持 | `DatabaseToolService` 服务端维护官方来源页与 MySQL/PostgreSQL 直链；`DatabaseBackupController` 下载只接产品名；2026-12-21 194 真实下载 68,540,492 字节、`SUCCESS`、按钮捕获 0%→98%，两次重下载任务均成功，证据 `03-数据中心/进度列与悬浮明细/进度列与悬浮明细.md` §十一 |
| SPI 提供（索引文件 cdc×2、connector×5）与消费（utils 层 `JdbcCsvLoader` 五方言） | 支持 | META-INF/extensions 索引登记，按名/默认取用；CSV 直灌实现已下沉 utils-support-datasource-starter，经 `JdbcCsvLoaders.find(url)` 解析 |
| 全量「文件导入」写入通道 | 支持 | `MonitorCsvSpoolSyncSink`（按段落盘 + 每段立即导入，失败留段重试；OVERWRITE 先 `TRUNCATE`）；`MonitorCsvSpoolSyncSinkTest` 3/3（真实 H2：跨段 7 行全导入并清目录、OVERWRITE 清空存量、方言不支持可读拒绝）；前端通道开关未做浏览器验收（见 §6） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| com.chua.datasource.support.csv.JdbcCsvLoader（消费） | mysql / mariadb / postgresql / h2 / duckdb | MysqlCsvLoader / MariadbCsvLoader / PostgresqlCsvLoader / H2CsvLoader / DuckdbCsvLoader | utils-support-datasource-starter | 支持 | 索引 META-INF/extensions/com.chua.datasource.support.csv.JdbcCsvLoader；本模块经 `JdbcCsvLoaders.find(url)` 取用（不写方言分支）；`MonitorCsvSpoolSyncSink` 是全量「文件导入」通道的消费方 |
| cdc | datasource-mysql | MysqlCdcCapabilityProbe | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.cdc |
| cdc | datasource-postgresql | PostgresqlCdcCapabilityProbe | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.cdc |
| connector | datasource-app | AppDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |
| connector | datasource-calcite | CalciteDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |
| connector | datasource-file | FileDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |
| connector | datasource-jdbc | JdbcDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |
| connector | datasource-socket | SocketDatasourceConnector | spring-support-datapool-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.datapool.support.spi.connector |

## 4. 任务：已完成

- ~~六文件效率复核中的固定正则与 Excel 日期格式复用~~（2026-12-22，证据：`DbColumnDef` 原文 1–576、`DbExcelSheetReader` 原文 1–192 连续全文阅读；方法内固定 Pattern 1→0、Formatter 1→0，FORMAT Locale 仍逐调用读取；`mvn -o -f spring-support-datapool-starter/pom.xml compile -DskipTests -Dmaven.test.skip=true` BUILD SUCCESS / EXIT=0，首轮重编译 2 文件；严格编码 BOM=0/NOT_UTF8=0/FFFD=0。未新增或执行本模块测试，非运行时验收）
- ~~全仓 `Class.forName` 收口到 `ReflectUtils`~~（2026-12-17，证据：本模块 2 处改为 `ReflectUtils.loadClass(...)`（`JdbcDriverSupport` / `MiddlewareDriverSupport` 的外部驱动加载），保留 `ClassNotFoundException` 语义；`mvn -o -q compile -Dmaven.test.skip=true` EXIT=0；BOM=0/严格 UTF-8/U+FFFD=0）

- ~~CDC 探测结果 60s 缓存（批量探测不反复连库）~~（2026-12-17 实现 / **2026-12-18 线上验证通过**，证据：`CdcCapabilityRegistry` 新增 `CACHE_TTL_MS=60000` / `CACHE_MAX_ENTRIES=256` / `CachedCapability` record 与 `fingerprintOf`（类型/地址/端口/库/账号/台账开关，不含口令），`probe` 拆成「查缓存 → `doProbe` → 回填」，**连接失败不缓存**。**部署**：本地 `mvn -o -pl spring-support-datapool-starter -DskipTests package` EXIT=0 → jar 1,570,486 B / SHA256 `785614EA1AA6EE0AD4123F34310B2FD95A209E483016A60BB604C2DA628E9DAB`，194 `upgrade-20261202\lib` 内旧包备份为 `*.bak-cache-20261218-112155`（1,568,012 B），按 `monitor.args` 精确匹配停 JVM（pid 42416）→ 覆盖 → `schtasks /Run /TN MonitorBackend`，落地 SHA 双端一致，就绪 740s（内存压力下）。**缓存与指纹失效实测**（194 直连 id=48，`temp/cdc-accept/verify-cache.log`）：置 1 后首次探测 **1.188s** `available=true/mysql-binlog`，立刻第二次 **0.206s**（命中缓存，约 6× 加速）同结论；`enabled=false` 后第一次 **0.095s** 即 `available=false`「未开启」（**没有拿到缓存的 true**，证明台账开关参与指纹）；再置 1 → **0.157s** 立刻回到 true；最后还原 0 → 0.076s false。全程 0.07~1.2s，无陈旧结论）
- ~~备份中心全面增强后端（按表重试 / 计划台账与调度 / 保留可配 / 自动校验回写 / 恢复建库与语句预览）~~（2026-12-16，证据：整批部署完成——194 `upgrade-20261202\lib` 的 datapool jar 替换为 SHA `9E85E038…`（1577048 B，备份 `*.bak-enhance1-20261215-191903`），停进程按 `monitor.args` 命令行精确匹配后 `schtasks /run /tn MonitorBackend` 拉起，上传/落地 SHA 双端一致；直连 `/plans` 200 空列表、`/history/stats` 含 `weekTotal/failureTop/avgDurationMs`、`/restore/preview` 对不存在目标回业务错误、`/config` 可读；浏览器复验通过统计下钻、导出当前页（863 B 内容一致）、队列抽屉、整任务重试（`/queue/38/retry` 200 → #38 SUCCESS）、计划新建停用→手动触发 #50（396 表 6m12s SUCCESS、历史「已校验」）→删除双路径、保留上限 5↔0 保存回读、恢复建库开关与只读预览（取消未执行）、操作列几何全部入视口、操作日志 BACKUP/BACKUP_DELETE 落库；写入数据已还原基线，详见 `D:\ch\验收报告\03-数据中心\备份中心验收文档\备份中心验收文档.md` §十九与同目录 `F2-01`～`F2-09` 截图。2026-12-16 09:00 补验收口：导出三档（当前页 2 行 / 筛选全部 2 行 / 已勾选 1 行，用页面钩子截取生成内容）与按表重试真实路径（造 item=FAILED 夹具 task 51 → `retry-tables` 返回 true → 执行后 `failedTables=[{sys_database_version, 数据源不存在: 999999}]`）均通过，夹具与日志已删回基线）
- ~~计划到点入队的多实例去重（CAS 抢占）~~（2026-12-16，证据：`BackupPlanService.tickPlans` 改为先按 `plan_next_run_at` 做条件更新抢占——`eq(id)` + `eq(plan_enabled,1)` + `eq(plan_next_run_at, 旧值)`，只有更新到 1 行的实例才 `enqueuePlan`，其余实例跳过；不再用 `updateById` 整体回写。① SQL 层实证（真实 MySQL，同一谓词连发三次）：A=1、B=0、C=0，行值只推进一次；② 运行时实证：造到点启用计划（id=5，datasource 999999 保证快速失败）后 45 秒内定时器入队**恰好 1 个**任务（#54），`plan_next_run_at` 由 `13:20:18` 推进到下一 cron 点 `2026-12-17 03:00:00`、`plan_last_task_id=54`、`plan_last_run_at=13:22:39`；再等 40 秒任务总数仍为 1（未重复入队）。夹具（计划/任务/历史 `queue-54-…`/操作日志）已全部删除并回读（plan=0、task54=0、oper_since=0）。`mvn -o -q -pl spring-support-datapool-starter compile` 与 `package` 均 EXIT=0，新 jar SHA `18855DA3…`）
- ~~数据库工具官方来源与下载契约收口~~（2026-12-21，证据：`DatabaseToolService` 服务端映射 MySQL/PostgreSQL 官方来源页与官方压缩包直链，`ToolView` 返回 `officialUrl`，保存/下载只接产品名；`mvn -o -q -f spring-support-datapool-starter/pom.xml package -DskipTests` BUILD 成功，jar SHA `3A808B2E4D23239EBBFBBEBA9D6D2C7F99F934595548A5505125A01C8F3AD77D`；194 备份 `*.bak-official-20261221-172354`，新 PID=6168，工具来源/真实字节下载/重下载浏览器证据见 `D:\ch\验收报告\03-数据中心\进度列与悬浮明细\results-enhancement-evidence.json`）
- ~~备份中心统计扩展（近7日成功率 / 失败Top数据源 / 平均耗时，仍走 `/history/stats` 同范围聚合）~~（2026-12-15，证据：194 直连验证 weekTotal=2、failureTop=[monitordb:2]、avgDurationMs=3196；2026-12-16 浏览器统计带与两处下钻均已真点通过）
- ~~恢复到新库（自动建库）真实链路~~（2026-12-16，证据：单表备份 #55 成功（`verifyStatus=PASS`，730 B）→ `/queue/55/merge` 出 961 B 脚本 → `POST /restore` 带 `createDatabaseIfNotExists=true` + `newDatabaseName=acc_restore_newdb_1216` 返回 true → 194 侧核实新库存在、仅含 `sys_database_version`（0 行，符合仅结构）、操作日志 `RESTORE/success=1`；验后 `DROP DATABASE` 并删除历史 #223、任务 #55、产物目录、merged 脚本与 13:52 后日志，回读 history=4/plans=0/task55=0/oper_since=0）
- ~~备份中心增强后端（历史服务端状态/范围/内容筛选与排序、统计端点、操作人落库与 V3.7 增列）~~（2026-12-14，证据：`mvn -o -pl spring-support-datapool-starter -am compile` EXIT=0，源文件 BOM=0/FFFD=0；浏览器复验待共享窗口）
- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`DatapoolAutoConfiguration` 全文与 imports 单行实测；`temp/module-quality-report.txt`）
- ~~文件表只读分支生产验收收口~~（2026-12-14，证据：`DbConsoleController` file 五端点真实链路 15/15 与浏览器真点，报告 `03-数据中心\文件表生产级验收\文件表生产级验收.md`；`filetable-prod-users` id=82 与复验 `filetable-prod2-users` id=83 已删除回读不存在；本地六格式探针全过，8082 宿主侧逐格式链路待后端恢复；复验后半程未稳定水合项见前端包 §6）
- ~~文件表多格式实测（8082 宿主侧）~~（2026-12-14，证据：补 `utils-support-excel-starter`/`utils-support-dbf-starter`/`javadbf` 到 8082 lib 后六格式经五端点全通，id 90–95 均已删回读，报告 `03-数据中心\文件表生产级验收\` 下 `formats-8082-output.txt`；8848 后半程仍在前端包 §5）
- ~~依赖瘦身：mongodb 驱动版本上提 parent 根 POM~~（2026-12-14，证据：5.13.0 inline 删除、5.15.0 由 spring-support-parent-starter dependencyManagement 单源托管；`mvn -o -llr clean compile` EXIT=0；debezium connector 版本缺失为本地仓 utils-support-debezium-starter 旧 POM 失效，与本次无关）
- ~~P3C 逐文件深度审查修复 PostgresqlCsvLoader 裸构造器实例化~~（2026-12-14，证据：CopyManager 构造改为 `ReflectUtils.newInstance`，`copyIn` 目标异常解包与驱动缺失显式异常不变；编码 BOM=0/UTF8=OK/FFFD=0；单文件影子编译 `javac` EXIT=0 后整模块 `mvn compile` 已于 23:49 真落盘 class，退出码以命令回传为准）
- ~~CSV 直灌 SPI 下沉 utils（本模块只留消费方）~~（2026-12-16，证据：`JdbcCsvLoader` / `MysqlCsvLoader` / `PostgresqlCsvLoader` 与索引迁到 `utils-support-datasource-starter` 的 `com.chua.datasource.support.csv`，本模块旧 `support/datasync/loader` 三个源文件与旧索引已删；`SyncTaskServiceImpl` 改为注入 utils 契约并把台账 `DatasourceJdbcInfo` 转 `JdbcCsvTarget`；`mvn -o -q compile -DskipTests -pl spring-support-datapool-starter` EXIT=0；真实 jar 上取用命中、`oracle` 回 null；编改文件 BOM=0/NOT_UTF8=0/FFFD=0）
- ~~全量同步「文件导入」通道（先落 CSV 分段、每段立即导入）~~（2026-12-16，证据：新增 `MonitorCsvSpoolSyncSink`（Flux → `JdbcCsvSpooler`，`csvSpoolRows` 行一段、失败留段重试、OVERWRITE 由 loader `truncate()` 清表）；`SyncTargetDTO` / `SyncTaskDTO` / `SyncTargetPlan` 增 `csvSpool`/`csvSpoolRows`，存档走既有 `ms_sync_task_targets` JSON（单目标开启时也写该 JSON，关闭即清空，复用了「从多目标退回单目标」的既有清理口径，**不加库列**）；保存期拒绝「非全量 / UPSERT / REPLACE / 方言无实现」，执行期再兜一次；`MonitorCsvSpoolSyncSinkTest` 3/3（真实 H2：跨段 7 行全导入且清目录、OVERWRITE 先清空、oracle 方言可读拒绝）；`mvn -o -f pom.xml clean compile` BUILD SUCCESS。前端通道开关的浏览器验收未做，见 §6）

## 5. 任务：进行中

- 六文件效率复核的完整人工阅读证据补齐（2026-12-22）：此前请求区间覆盖全文，但返回内容存在截断；须按较小区间补读缺失内容，不能以请求行数证明全文审阅。§4 本轮完成项仅证明授权代码修改的编译/测试/编码验证，不代表六文件审阅整体完成。
- 逐文件效率复核（2026-12-22）：`BackupQueueService` 文件名/历史ID时间格式复用缓存时保留当前 FORMAT Locale；待本批编译与编码校验，队列业务和事务语义不变。


- 自动校验未通过时的告警留痕（2026-12-16 开始；代码已落：`autoVerifyAndRecord(path, context)` 新重载，校验未通过或抛错时补一条 `BACKUP_VERIFY`（成功=0、明细复用 `verifyDetail`）；直接备份传 `logContext`、队列收口传 `taskContexts.get(id)`（get 不 remove，避免抢掉 `recordOperLog` 的操作人）；`mvn -o -f <module>/pom.xml compile` EXIT=0。**运行时未实测**：需「备份成功但产物校验失败」场景，现有环境无法自然构造；且本轮 `target/` 被他会话 `mvn clean` 清空、reactor 被 `spring-support-delta-lake-starter` 缺版本 POM 卡住，未重新打包部署。前置：下次整批时部署，并造一个校验必失败的产物后触发一次直接备份）
- 备份中心增强浏览器复验（2026-12-14 开始；已收口，见 §4：2026-12-16 完成整批部署与全项复验，含导出三档与按表重试真实路径；剩余仅有 194 环境侧的整组刷新事项，见 §6）
- ~~文件表管理台门控收口（后端）~~（2026-12-15，证据：`mvn -o -pl spring-support-datapool-starter -DskipTests compile` BUILD SUCCESS；802 最终补丁整包替换 8082 业务口 200，`filetable-gate-accept.cjs` 21/21 全过（CSV 只读导出 rowCount=5 + 12 类写操作可读拒绝 + 数据不变 + 删源回读），见 `03-数据中心\文件表生产级验收\gate-backend-output.txt`；前端门控与浏览器验收仍在下条）
- MySQL 官方例子全 Engine 实测（管理台复验，2026-12-14 开始；范围：employees 示例库经 datapool 管理台五端点对 JDBC/file 的只读链路复验；本地 Engine 探针已 44/44 落 `03-数据中心\文件表生产级验收\文件表生产级验收.md`「MySQL 官方例子全 Engine 实测」章节；阻塞：8082 间歇不可达）

## 6. 任务：未完成

- CSV 直灌真实落库回归（bulkImport 与全量「文件导入」通道）（原因：本轮只做到 SPI 可达、分段器单测（真实 H2）与编译绿，未在真实 MySQL/MariaDB/PostgreSQL/DuckDB 目标跑 `LOAD DATA` / `COPY`；前置：可用目标库 + 8082 新 datapool/utils 成对 jar，断言写入行数与目标表行数一致、失败目标如实报错）
- 全量「文件导入」通道的前端浏览器验收（原因：同步向导新增「写入通道：普通 JDBC / 文件导入」与「每段行数」，含切模式自动退回普通通道、UPSERT 时置灰；本轮只做定向类型检查（触碰文件 0 报错），未在 8848 真点——194:8082 局域网访问仍被环境拦截。前置：后端可达后真点保存/回读/执行一次并核对目标表行数）
- 备份中心全面增强的剩余验收：**已收口**（2026-12-16 补验：导出三档内容全部核验通过；按表重试真实路径以 task 51 / item FAILED 夹具验证返回 `true` 并产出 `failedTables` 表级错误，夹具与日志已删回基线）
- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）
- 全量 reactor 构建恢复（原因：`spring-support-delta-lake-starter/pom.xml` 声明 `utils-support-delta-lake-starter` 未给版本、根 POM 也无对应 `dependencyManagement` 条目，`mvn -pl ...` 在读取工程阶段即失败（他会话在途）；期间后端单模块编译/打包用 `mvn -o -f <module>/pom.xml compile|package`。另：`target/` 会被他会话 `mvn clean` 清空，部署前必须即编即传，不能复用昨天的 target 产物）

## 7. 上下文说明（大任务后必更新）

- 六文件阅读证据更正（2026-12-22）：下文此前使用的“人工全文审阅”“全文读取”“连续全文阅读”表述不成立，应理解为“工具请求范围覆盖全文，已返回上下文的候选复核”；截断部分仍待补读。已验证的最小代码修改及编译、测试、编码结果不受影响，完整五维审阅任务仍在 §5，不能报告整体完成。
- 六文件人工全文审阅（2026-12-22，行号为改前）：`DbColumnDef` 1–576，SHA256 前缀 `A43BE5E96FE29F5E`；分配：仅将 283 行固定 Pattern 提升；结构：312 行有序去重不可换无序集合，容量候选未改；重复计算：191/276/491/565/568 行隐式正则仅留候选；访问：逐字符校验与参数绑定保留；流水线：422 行 quoted 中间集合与异常分支 reduce 可再审，不改 DDL 语义。`DbExcelSheetReader` 1–192，SHA256 前缀 `503860B531B3CE01`；分配/重复计算：134 行日期 formatter 结构共享、每单元格仍读 FORMAT Locale；结构：96 行 matrix 容量可估但未改；访问：90 行首扫列宽是处理不等长行的契约；流水线：工作簿物化、公式求值失败回落均保留。自动文本扫描只作定位，不能替代上述人工审阅；无吞吐提升结论。
- 关键类/入口：`DatapoolAutoConfiguration`（imports 单行；全包组件+Mapper 扫描）、`DatapoolProperties`（`enabled`/连接 TTL）、§4 已落的备份中心与文件表五端点（`DbConsoleController`）。
- 2026-12-21 工具契约收口：`DatabaseToolService.ToolView` 返回 `officialUrl`，下载接口按产品选择 MySQL/PostgreSQL 官方直链；datapool jar `3A808B2E...` 已按 exploded-lib 口径发到 194，新 PID=6168。真实 PostgreSQL 下载 68,540,492 字节、按钮捕获 0%→98%、两次重下载成功，下载临时文件已清理。证据见进度列报告 §十一。
- 当前有效口径：无 `@ConditionalOnProperty` 总开关行，随宿主装配生效（§2 原扫描行属实）；服务信息标志读 `properties.isEnabled()` 与 TTL 配置，改名需同步前端开关表。
- 易踩坑：`@EnableScheduling` 在本配置内开启，引入即带定时副作用（R5，宿主评估）；新建子包组件须在本包扫描范围内存放，包外类静默漏装配。
- 最近一次大任务结论：2026-12-16 备份中心全面增强已完成整批部署与**全项**复验，并补上「计划到点入队的多实例去重」。
  - **去重口径（CAS 抢占，不引入选主/分布式锁）**：`tickPlans` 先做条件更新 `WHERE id=? AND plan_enabled=1 AND plan_next_run_at=<扫描到的旧值>` 把 `plan_next_run_at` 直接写成下一次 cron 点，只有 `affected==1` 的实例才 `enqueuePlan`；失败分支把下次时间顺延 5 分钟，成功分支才回写 `plan_last_task_id/plan_last_run_at`。**不要退回 `updateById(plan)` 整体回写**——那会让每个实例都各自入队一次。
  - **部署口径（本轮真实踩坑）**：datapool 新 jar 不能单独上线。源码已把 CSV loader 迁到 `utils-support-datasource-starter` 的 `com.chua.datasource.support.csv.JdbcCsvLoader`，而 194 lib 里 12-13 的旧 utils-datasource 没有该类 → 只换 datapool 会 `ClassNotFoundException: com.chua.datasource.support.csv.JdbcCsvLoader` 直接启动失败（`Application run failed`）。定版：**datapool 必须与 utils-datasource 同批部署**（本次成对：utils-datasource `75BBB55E…` / 563691 B + datapool `18855DA3…` / 1558925 B），各自带 `.bak-pair-<stamp>` 备份，可一键回滚。
  - **停进程口径**：按 `monitor.args` 命令行匹配而不是只按 8082 监听 PID——慢启中的实例尚未监听却持有 jar 句柄。
  - **判活口径**：按 PID 过滤 `boot.log`（`Select-String 'pid号'`），并真打一次登录；`boot.log` 是追加式共享日志，不能只看「最后一次 Started」。194 内存仅剩几十 MB 时启动可达 15 分钟以上，别把慢启当故障。
  - **验收口径**：`retryTables` 只放行 FAILED/SKIPPED 的 item（item=DONE 返回 false 是设计）；浏览器会拦截连续自动下载，导出类验收应断言前端生成内容而非只等文件落地；`el-input-number` 用原生 setter + `input/change` 才落 v-model。
  - **能力实证**：保留策略不是「只显示」——`buildBackupConfig` 把 `retentionDays/maxBackupCount` 传给 utils 的 `DatabaseBackupConfig`，由备份构建侧执行清理；「恢复到不存在的库」由 `ensureDatabaseExists` 建库后恢复（实测 `acc_restore_newdb_1216`：库与表真实建立、`RESTORE` 日志成功，验后 DROP）。
- CSV 直灌 SPI 归属（2026-12-16 定版）：`JdbcCsvLoader` / `JdbcCsvTarget` / `JdbcCsvSpooler` / `JdbcCsvLoaders` 与五方言实现（mysql/mariadb/postgresql/h2/duckdb）属 utils 层 `com.chua.datasource.support.csv`，本模块只保留「`JdbcCsvLoaders.find(url)` 解析 + `DatasourceJdbcInfo → JdbcCsvTarget` 转换 + 全量文件导入编排（`MonitorCsvSpoolSyncSink`）」。改名/迁包时索引文件名与行内 FQN 必须同改，且不得在本模块再放第二份实现（R4 重复实现 = S0）。**发版必须成对**：新的 datapool jar 依赖 `utils-support-datasource-starter` 里的这些类，旧 utils jar 会让取用落空/启动即 `ClassNotFoundException`，两个 jar 必须同批替换。**文件导入开关不进库表**：只存 `ms_sync_task_targets` JSON（单目标开启时也写该 JSON，关闭即清空），不要为它加列——加列要递进 init 版本，且多目标本来就只有 JSON 一处权威。
- CDC 探测结果缓存（2026-12-17）：`CdcCapabilityRegistry.probe(row, connection)` 按数据源 id 缓存 60s（`CACHE_TTL_MS`、上限 256 条，超出整体清空），指纹 = 类型/地址/端口/库/账号/台账开关（**不含口令**，口令不应进入任何可比较字符串）；指纹变化或过期即失效。**「无法建立连接」不缓存**——那是瞬时状态，缓存 60s 会让用户修好网络后仍看到旧失败。加缓存的原因：数据源中心左栏可批量探测，逐个源都要建一次连接；`probe` 同时被同步任务执行路径消费，缓存让重复配置校验不再反复连库。改台账开关/编辑数据源会改变指纹，天然失效，不需要显式 evict。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
