模块：spring-support-scatter-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-scatter-starter｜构建：pom.xml｜最后更新：2026-12-17

## 1. 模块说明

- 一句话定位：scatter 组网与自平衡转发的管理面（成员/拓扑/服务池/健康/熔断诊断、跨节点聚合与运行期写操作），供宿主 JVM 内查看本节点视角的组网态势。
- 依赖方向：上游依赖 utils 的 scatter 契约与发现实现、common 的 OAuth 契约；下游为 monitor/system 等宿主装配后通过 `/scatter/**` 暴露。
- 边界：归属本模块——组网成员、转发统计、熔断、健康与聚合的只读管理面及排空/策略/权重/同步等运行期写操作；不归属——渠道、账号、消息等业务规则（见规则.md R1/R2），宿主只装配不复制业务。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：与 utils `Scatter`/`ScatterServiceDiscovery` 契约协作取成员与服务池；与 common OAuth 契约做写端点鉴权与审计，不自建用户体系。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 3 处 ConditionalOnProperty） | 支持 | enabled、self-balance、write-enabled（详见模块 README 开关表） |
| HTTP 端点 | 支持 | /scatter/admin,/scatter,/events/stream |
| 成员服务端排序与分页 | 支持 | `ScatterManagementController.members` 的 `sort/order/page/pageSize`，前端 `getScatterMembersPage` 透传（`serviceManage.ts`） |
| 健康结构化检查 | 支持 | `ScatterManagementController.health` 的 `checks[]`（scheduler/lastRound/members），老字段不变 |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |
| DNS 发现模式配置映射（`plugin.scatter.dns-*`） | 支持 | `ScatterProperties` 新增 7 项 + `ScatterConfiguration.scatter(...)` 映射为 `discovery("dns")` + `options`（`dns.zone`/`dns.resolver`/…）；`ScatterConfigurationPortalTest#dnsPropertiesBindAndDefaults` 绑定断言 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-scatter-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~TCP/UDP 配置面分离：`plugin.scatter.protocol=udp` 时 `seeds` 与 `subnet` 直接抛 `IllegalStateException`（UDP 只做广播/多播，不承担 seed 引导与网段扫描）；同一轮把 scatter 的发现/节点/帧传输/远程客户端收敛为 SPI，`ScatterSyncHelper` 按节点协议选传输~~（2026-12-18，证据：`mvn -o -f spring-support-scatter-starter/pom.xml test` → `Tests run: 12, Failures: 0, Errors: 0, Skipped: 0` BUILD SUCCESS，其中 `udpRejectsSeedAndSubnet` 锁定启动失败语义）

- ~~修复陈旧断言：`ScatterConfigurationPortalTest#propertiesPrefixAndDefaults` 仍按 `management.enabled=false` 断言，与 2026-12-16 起的缺省 `true` 冲突（HEAD 即红，非本次引入）~~（2026-12-17，证据：`mvn -o -f spring-support-scatter-starter/pom.xml test` → `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0` BUILD SUCCESS）

- ~~DNS 服务发现配置映射：新增 `plugin.scatter.dns-zone / dns-server-address / dns-resolver-name / dns-server-name / dns-publisher-name / dns-server-port / dns-ttl`，在 `scatter(...)` 中映射为 `builder.discovery("dns")` + `builder.option(...)`（scatter 核心只认发现提供者 SPI 与 `options`，DNS 实现归 utils-support-dns-starter）~~（2026-12-17，证据：`mvn -o -f spring-support-scatter-starter/pom.xml test -Dtest=ScatterConfigurationPortalTest#dnsPropertiesBindAndDefaults` Tests run: 1, Failures: 0；README 配置总表/逐项详解/发现模式示例与本文档同步）

- ~~管理面总开关缺省开启：`plugin.scatter.management.enabled` 改 `matchIfMissing=true` + 属性默认 `true`（写端点 `write-enabled` 仍缺省关闭）~~（2026-12-16，证据：compile EXIT=0；两宿主未部署本模块，现网无影响）

- ~~组网管理面增强：成员服务端排序、健康结构化检查~~（2026-12-14，证据：`ScatterConfigurationPortalTest` 10/10 BUILD SUCCESS）
- ~~Spring scatter README 零配置与全配置完善（基本自动集群口径：缺省开启、组网端口 `server.port+12345` 推导、业务端点启动自动登记；补齐 forward-streaming/cluster 配置、Bean 矩阵含 `scatterRuntimeState`/`scatterMemberEventHistory`/`scatterAdminController`、管理端点全集与写端点全集/同步任务端点、流式断流与聚合不可达口径，并纠正过时的整包流式与 `shouldForward` 表述）~~（2026-12-15，证据：`mvn --% -o test -f spring-support-scatter-starter/pom.xml -Dmaven.test.skip=false -DskipTests=false -Dtest=com.chua.starter.scatter.ScatterConfigurationPortalTest` Tests run: 10, Failures: 0, Errors: 0, Skipped: 0 与 @Test 10 一致；README/MODULE.md BOM=False/FFFD=False；本仓只提交 README.md 与 docs/MODULE.md 两文件）

## 5. 任务：进行中

- 无（Spring scatter README 零配置与全配置完善已完成，见 §4）
- 无本次 Scatter 增强进行中项；其余未完成项见 §6

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`ScatterManagementController`（只读管理面与聚合）、`ScatterAdminController`（写端点）、`ScatterForwardEngine`/`SelfBalanceFilter`（转发与熔断）、`ScatterMetrics`（转发统计与分钟时序）。
- 当前有效口径：成员排序在服务端过滤后、分页前执行（`sort/order`）；健康端点除老字段外还有 `checks[]` 三项结构化结论；写端点走宿主既有鉴权与审计。
- 易踩坑：`getWeight()` 是原始 `double`（不可判 null）；发现间隔方法是 `getAutoDiscoveryInterval()`；成员排序方向缺省数值型降序、`serverId` 升序。
- 最近一次大任务结论：DNS 发现模式已可从 Spring 配置启用（`plugin.scatter.dns-*` 7 项 → `discovery("dns")` + `options`，zone 非空才生效），DNS 实现与三门户归 `utils-support-dns-starter`（scatter 核心零 DNS 类型依赖）；`propertiesPrefixAndDefaults` 的陈旧断言已修，整类 **11/11** 绿。此前管理面增强（成员排序、健康结构化检查）已落地，但**浏览器逐控件生产级验收仍未打通**，不以登录通过冒充面板通过。
- DNS 配置口径：`dns-server-port` 缺省 53（需管理员权限），非特权环境用 5353/0（0=系统分配）；`dns-resolver-name` 缺省 `jndi`，`dnsjava` 需宿主引入 `utils-support-dns-starter`；`dns-publisher-name` 与 `dns-server-name` 二选一（内嵌优先），云 DNS 需另引实现。**未引入 dns-starter 时 `discovery=dns` 会告警并回落 route（tcp 网段 gossip）**，不静默当 DNS 用。
- TCP/UDP 配置面分离（2026-12-18）：`plugin.scatter.protocol=udp` 时 **`seeds` 与 `subnet` 会直接启动失败**（`IllegalStateException`，UDP 只做广播/多播）；需要 seed 引导请用 `tcp` 或 DNS 发现。`ScatterConfigurationPortalTest#udpRejectsSeedAndSubnet` 锁定该行为。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
