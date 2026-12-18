模块：spring-support-configcenter-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-configcenter-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：远程配置中心加载与热更新（Nacos/Apollo/ZooKeeper/Redis 协议，`plugin.config-center` 前缀）。
- 依赖方向：上游为远程配置中心连接（`protocol/address` 等配置）；下游：宿主开启 `plugin.config-center.enable=true` 后自动装配与热更新生效。
- 边界：归属本模块的是配置加载/绑定/热刷新机制；不归属各业务自身的配置语义（见规则.md R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `ConfigValueAutoConfiguration`（单行，实测）；另有环境后置处理器 `ConfigCenterConfigurationEnvironmentPostProcessor` 于启动早期绑定同一 `ConfigCenterProperties`。
- 协作契约（与相邻模块）：总开关 `enable` 缺省 true（§2 注解与属性类注释一致），协议四选一由 `protocol` 决定；远端不可达时环境后处理器降级继续启动（WARN + 服务信息标记不可用），不阻断应用启动。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关（共 1 处 ConditionalOnProperty） | 支持 | enable（详见模块 README 开关表） |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-configcenter-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~模块级总开关缺省开启：`plugin.config-center.enable` 改 `matchIfMissing=true` + 属性默认 `true`，并给 `configCenter.start()` 加降级（远端不可达只 WARN 不阻断启动）~~（2026-12-16，证据：compile EXIT=0；两宿主未部署本模块，现网无影响）

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`ConfigCenterProperties`/`ConfigValueAutoConfiguration` 源码与 imports 单行实测；`temp/module-quality-report.txt`）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`ConfigValueAutoConfiguration`（imports 单行，`@ConditionalOnProperty(PRE, "enable", havingValue="true")`）、`ConfigCenterProperties`（`PRE = "plugin.config-center"`，`ignoreInvalidFields=true` 全文示例在类 javadoc）、`ConfigCenterConfigurationEnvironmentPostProcessor`（启动早期绑定）。
- 当前有效口径：`enable` 缺省 true；开启后环境后处理器按 `protocol` 取 SPI 建连，远端不可达时降级继续启动（后置处理器 WARN 后返回，Bean 层取不到实例也直通）；热更新三子开关默认均 true（value/config-value 注解与防抖 100ms，见属性类示例注释）。
- 易踩坑：`ignoreInvalidFields=true` 会吞绑定错误，配置写错时先查日志而非断言未装配；`namespace-id` 缺省回落 `spring.profiles.active`，多环境同中心时先核归属命名空间。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 与 §7 四槽（证据：`ConfigCenterProperties.java` L9–44 与 `ConfigValueAutoConfiguration.java` L31–32、imports 单行实测）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
