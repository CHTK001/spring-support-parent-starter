模块：spring-support-osgi-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-osgi-starter｜构建：pom.xml｜最后更新：2026-12-24

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 5 处 ConditionalOnProperty） | 支持 | `plugin.osgi.deploy.enabled`（无 matchIfMissing）、`plugin.osgi.endpoint.enabled`（无 matchIfMissing）、`plugin.osgi.shell.enabled`（无 matchIfMissing）、`plugin.osgi.server.enabled`（无 matchIfMissing，注意是单键 `plugin.osgi.server.enabled`）、`plugin.osgi.source.enabled`（matchIfMissing，详见模块 README 开关表） |
| HTTP 端点 | 支持 | /osgi |
| 管理端点访问门禁 | 支持 | `OsgiMonitorController#requireEndpointAccess`（`@ModelAttribute`，覆盖全部 25 端点）+ `OsgiProperties.Endpoint#accessToken/allowPrivateNetwork`；单测 25/25（含门禁 4 项，2026-12-24 弱断言清理后）、194 真实链路 403/200；见 §4 与报告 `07-平台能力/OSGi管理端点鉴权加固` |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-osgi-starter | 支持（无 SPI） | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~依赖瘦身：configuration-processor optional→provided~~（2026-12-14，证据：仅构建期元数据生成，转 provided 不传递；`mvn -o -llr clean compile` EXIT=0）
- ~~`/osgi/**` 管理端点访问门禁（漏洞修复）~~（2026-12-17，证据：单测 27/27（含新增 6 项门禁用例）+ `compile` EXIT=0 + 194:8082 真实链路双阶段实测，报告 `D:\ch\验收报告\07-平台能力\OSGi管理端点鉴权加固\OSGi管理端点鉴权加固.md`）。结论：`OsgiMonitorController` 增 `@ModelAttribute` 门禁一处覆盖全部 25 个端点；`OsgiProperties.Endpoint` 新增 `access-token` / `allow-private-network`；判定体抽为包内静态 `checkEndpointAccess(...)` 便于直接断言；令牌走 `MessageDigest.isEqual` 常量时间比较，未配令牌时只放行回环 + RFC1918（默认），其余 403。真实链路：配令牌后无令牌/错令牌（含只读、jar 下载、带 CSRF 的写请求）一律 403，正确令牌 200 且写端点照常进业务（400「bundle 不存在」）；撤掉令牌后内网来源恢复 200（前端不受影响）。
- ~~`OsgiMonitorControllerTest` 弱断言与私有反射用例清理~~（2026-12-24，证据：`mvn -o -f pom.xml -pl spring-support-osgi-starter test "-Dtest=OsgiMonitorControllerTest" "-DskipTests=false" "-Dmaven.test.skip=false"` → Tests run: 25, Failures: 0, Errors: 0, Skipped: 0）。删除仅 `assertDoesNotThrow` 的回环/内网放行两条，放行覆盖并入拒绝边界用例；卸载、生命周期、上传限额、jars 索引全部改经公开 `uninstall/start/install/jars` 驱动并断言真实结果，移除 `invokePrivate`。

## 5. 任务：进行中

- ~~OSGi 按 id 装配~~（2026-12-15，证据：`spring-support-osgi-starter` compile EXIT=0）。结论：`OsgiProperties` 新增 `plugin.osgi.id`（缺省 `default`），`OsgiAutoConfiguration#osgiLauncher` 按 id 创建 `FelixOsgiLauncher` 单实例（单实例装配不变，id 只作命名与认领键）；服务发布门面在服务器装配时注入该唯一实例，未装配服务器设施时仍为 no-op；`ServiceProvider` 动态视图只集成 `default`（解析器侧保证），其余服务器侧 Bean（shell/部署监听/桥接/观测端点）继续绑当前单实例，非 `default` 实例不自动接管这些能力。
- ~~bundle 全自动解析~~（2026-12-15，证据：真启探针 6/6（真 `BundleSpiAutoPublisher` + 门面，bundle 零 Activator 零索引）；compile EXIT=0）。结论：`BundleSpiAutoPublisher` 改为扫描+索引并集发现（`@Spi` 注解优先，不再二选一）；`HostSpiRegistryBridge` 登记全部 `@Spi` 别名（无别名回落唯一名），去掉「同名已登记即整跳」短路，同一实例同名重复登记靠标记集去重；宿主零配置：bundle 只写 `@Spi` + 正确 manifest（接口与注解包经系统包/`Import-Package` 共享），STARTED 自动扫描→实例化→发布→桥接，停止/更新/卸载自动反注册。
- ~~发布链下沉 utils~~（2026-12-15，证据：纯 Java 探针 8/8、Spring 路径回归 6/6、compile EXIT=0）。结论：`BundleSpiAutoPublisher` 改为薄委托（保留 `(launcher, publisher, options)` 签名与 `init/destroy`；优先复用框架内置发布器并同步 `plugin.osgi.spi.*`，否则经 `DefaultOsgiServicePublisher#felixPublisher()` 复用同一注册通道），Spring 侧重复桥实现已删；`DefaultOsgiServicePublisher`（Spring Bean→OSGi，`@Spi` 约束）语义不变。
- ~~194 exploded lib 部署复验（本轮三项：按 id / 无缝接入 / 发布链下沉）~~（2026-12-16，证据：`D:\monitor\boot.log` + 真实 HTTP 200）。部署口径：停 8082 精确 PID → 备份三 jar（`.bak-osgi-20261215-204732`）→ 上传 SHA256 双端一致 → 覆盖 `D:\monitor\upgrade-20261202\lib\{utils-support-common-starter,utils-support-osgi-starter,spring-support-osgi-starter}-4.0.0.51.jar` → MaintenanceOff → `schtasks /run /tn MonitorBackend`。**部署后首轮 194 内存耗尽（`FreeMB=78/7908`、`COMMIT=18570/19942`）导致 `/ms/server/host` 与 `/osgi/stats` 30s 超时（`000`），经用户授权重启 194 后内存回到 `FreeMB=3315`、`COMMIT=5156/16100`**，复验结果：`/ms/server/host` 200（34ms）、`/actuator/health` 200、`/osgi/stats` 200、`/osgi/bundles` 200。现场三条关键日志：① `c.chua.osgi.support.FelixOsgiLauncher: [osgi] 内置 SPI 自动发布已启用 (id=default, maxScanClasses=2000)`；② `c.c.s.o.s.publish.BundleSpiAutoPublisher: [OSGi] 复用框架内置 SPI 自动发布器`（薄委托复用内置、**未双挂**）；③ `[osgi] OSGI framework started successfully (id=default)`。重启后 `/osgi/stats` 返回 `"id":"default"`，gogo runtime/command/shell 三个 bundle 全 `ACTIVE`，服务注册表 28 类；`OsgiSpiBeanPublisher` 候选 19 / 发布 25 注册。

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：所有装配门控（server/shell/endpoint/deploy/source）**缺省关闭**，属特权面例外。`/osgi/**` 目前**没有** `@Permission` / `@TokenForIgnore`（`OsgiMonitorController` 类级无鉴权注解，且本模块未依赖 `spring-support-common-starter`），但自 **2026-12-17** 起模块内建一层最小门禁（`@ModelAttribute` 调 `checkEndpointAccess(...)`，覆盖全部端点含只读与 jar 下载）：`plugin.osgi.endpoint.access-token` 非空 → 任何来源必须带 `X-OSGi-Token` 或 `Authorization: Bearer`（`MessageDigest.isEqual` 常量时间比较）；令牌为空 → 只放行回环与 RFC1918（`allow-private-network` 默认 true，置 false 收敛到仅回环）；其余 403（`ResponseStatusException`）。仍然**不引入** common-starter 依赖（避免把 common 的整套自动配置带进宿主，R5）；生产部署仍建议配令牌或由前置网关鉴权——也可在宿主把 `spring.autoconfigure.exclude`/profile 里把 endpoint 保持关闭。
- 易踩坑：`plugin.osgi.id`（2026-12-15 新增，缺省 `default`）只是当前单实例装配的认领键，改非默认 id 后 `ServiceProvider` 动态视图（只集成 `default`）不会跟随——非默认实例不接管 shell/部署监听/桥接/观测端点，宿主需显式处理；发布门面按唯一 Felix 实例注入，框架未装配时恒 no-op（与服务器门控关闭等价），不要误判为配置未生效。**194 部署判活**：整机内存耗尽时 `/ms/server/host` 与 `/osgi/stats` 会 30s 超时（`000`），此时用 `D:\monitor\boot.log` 判成败（内置发布器启用 / 复用内置 / framework started id=default），别当部署失败重复重启；**该机 `COMMIT≈19.9G/耗时 20h` 就会耗尽内存（`FreeMB<100`），重启 194 可一次性恢复（实测 `FreeMB 78→3315`、`COMMIT 18570→5156`），重启前确认 sshd/Redis 为 Automatic（2026-12-16 实测两者自启成功）**。
- 最近一次大任务结论：2026-12-17 `/osgi/**` 管理端点访问门禁（此前零鉴权：只读端点泄漏内部服务类型、jar 可被匿名下载、写端点仅靠 CSRF 双提交即可执行 → 已加 `access-token` / 回环+内网判定，403 收口；当时单测 27/27 + 194 双阶段真实链路，详见 §4 与安全报告；2026-12-24 清理弱断言后单测 25/25，卸载/生命周期/上传限额/jars 全走公开入口）；2026-12-16 194 部署复验闭环（三 jar SHA256 双端一致 → 内存耗尽超时 → 用户授权重启 → `/ms/server/host` 200/34ms、`/osgi/stats` 200 且 `"id":"default"`、bundle 全 ACTIVE），2026-12-15 OSGi 按 id 装配与发布链下沉（证据：compile EXIT=0；契约与持有层见 utils common/osgi §4）
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
