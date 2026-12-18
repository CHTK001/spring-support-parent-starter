模块：spring-support-cdp-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-cdp-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：CDP 调试模块：引擎服务、REST 控制器、WebSocket 端点与实时页面反向代理（`CdpAutoConfiguration` javadoc）。
- 依赖方向：上游以本模块组件扫描与 `CdpProperties`（`spring.cdp.*`）为准；下游：引入 `spring-support-cdp-starter` 的宿主即获得完整 CDP 能力。
- 边界：归属本模块的是 CDP 引擎/控制器/WS 端点装配；不归属业务应用逻辑（见规则.md R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `com.chua.starter.cdp.config.CdpAutoConfiguration`（单行，实测）；`@ComponentScan("com.chua.starter.cdp")`。
- 协作契约（与相邻模块）：`spring.cdp.enabled=false` 可整体关闭（配置类注释明示；开关注入口径以 `CdpProperties` 为准）。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /events |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-cdp-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`CdpAutoConfiguration` 源码与 imports 单行实测；`temp/module-quality-report.txt`）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`CdpAutoConfiguration`（imports 单行，`@ComponentScan` 全包 + `@EnableConfigurationProperties(CdpProperties.class)`）、`CdpController`（`@RestController @RequestMapping(CdpConstants.API_PREFIX)`，前缀常量驱动，§2 `/events` 为现行扫描值）。
- 当前有效口径：无独立 `@ConditionalOnProperty` 总开关行，整体开关走 `spring.cdp.enabled=false` 配置属性（与配置类 javadoc 一致），勿按其它 starter 的 `plugin.*.enabled` 猜前缀。
- 易踩坑：`@ComponentScan` 全包扫描，本模块包内类即默认装配；控制器前缀读常量 `API_PREFIX`，改常量即改端点，§2 路径断言须以常量现值为准。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 与 §7 四槽（证据：`CdpAutoConfiguration.java` 全文 22 行与 imports 单行实测）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
