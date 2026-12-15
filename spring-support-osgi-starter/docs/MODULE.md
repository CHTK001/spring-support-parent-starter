模块：spring-support-osgi-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-osgi-starter｜构建：pom.xml｜最后更新：2026-12-15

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
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-osgi-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~依赖瘦身：configuration-processor optional→provided~~（2026-12-14，证据：仅构建期元数据生成，转 provided 不传递；`mvn -o -llr clean compile` EXIT=0）

## 5. 任务：进行中

- ~~OSGi 按 id 装配~~（2026-12-15，证据：`spring-support-osgi-starter` compile EXIT=0）。结论：`OsgiProperties` 新增 `plugin.osgi.id`（缺省 `default`），`OsgiAutoConfiguration#osgiLauncher` 按 id 创建 `FelixOsgiLauncher` 单实例（单实例装配不变，id 只作命名与认领键）；服务发布门面在服务器装配时注入该唯一实例，未装配服务器设施时仍为 no-op；`ServiceProvider` 动态视图只集成 `default`（解析器侧保证），其余服务器侧 Bean（shell/部署监听/桥接/观测端点）继续绑当前单实例，非 `default` 实例不自动接管这些能力。
- ~~bundle 全自动解析~~（2026-12-15，证据：真启探针 6/6（真 `BundleSpiAutoPublisher` + 门面，bundle 零 Activator 零索引）；compile EXIT=0）。结论：`BundleSpiAutoPublisher` 改为扫描+索引并集发现（`@Spi` 注解优先，不再二选一）；`HostSpiRegistryBridge` 登记全部 `@Spi` 别名（无别名回落唯一名），去掉「同名已登记即整跳」短路，同一实例同名重复登记靠标记集去重；宿主零配置：bundle 只写 `@Spi` + 正确 manifest（接口与注解包经系统包/`Import-Package` 共享），STARTED 自动扫描→实例化→发布→桥接，停止/更新/卸载自动反注册。
- ~~发布链下沉 utils~~（2026-12-15，证据：纯 Java 探针 8/8、Spring 路径回归 6/6、compile EXIT=0）。结论：`BundleSpiAutoPublisher` 改为薄委托（保留 `(launcher, publisher, options)` 签名与 `init/destroy`；优先复用框架内置发布器并同步 `plugin.osgi.spi.*`，否则经 `DefaultOsgiServicePublisher#felixPublisher()` 复用同一注册通道），Spring 侧重复桥实现已删；`DefaultOsgiServicePublisher`（Spring Bean→OSGi，`@Spi` 约束）语义不变。

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：
- 当前有效口径：
- 易踩坑：`plugin.osgi.id`（2026-12-15 新增，缺省 `default`）只是当前单实例装配的认领键，改非默认 id 后 `ServiceProvider` 动态视图（只集成 `default`）不会跟随——非默认实例不接管 shell/部署监听/桥接/观测端点，宿主需显式处理；发布门面按唯一 Felix 实例注入，框架未装配时恒 no-op（与服务器门控关闭等价），不要误判为配置未生效。
- 最近一次大任务结论：2026-12-15 OSGi 按 id 装配落地（证据：compile EXIT=0；契约与持有层见 utils common/osgi §4）
