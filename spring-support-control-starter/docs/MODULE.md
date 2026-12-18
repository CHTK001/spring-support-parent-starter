模块：spring-support-control-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-control-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：WebRTC 远程控制装配：`WebRtcServer`（`/webrtc` 信令）+ 控制器，桌面采集/键鼠注入经 SPI 能力（`ControlAutoConfiguration` javadoc）。
- 依赖方向：上游 `ControlProperties`（`PREFIX.enabled/token`）与 WebRTC SPI（`utils` 层 `WebRtcService`/`ScreenCaptureService`）；下游：开启且令牌非空的宿主获得信令服务。
- 边界：归属本模块的是装配与信令服务装配；不归属桌面采集/键鼠注入实现本身（经 SPI 能力的 `ScreenCaptureService`/`ControlService`，见 R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `ControlAutoConfiguration`（单行，实测）；`@Import(ControlController.class)` + 自定义条件 `ControlEnabledCondition`（非 `@ConditionalOnProperty`，代码条件）。
- 协作契约（与相邻模块）：自定义 `WebRtcService` Bean 可由宿主提供，本模块 `@ConditionalOnMissingBean` 只在缺失时补默认服务器；信令令牌缺失拒绝装配、不自动补。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 配置开关 | — | 无独立总开关，随宿主装配生效（细节见模块 README） |
| HTTP 端点 | 支持 | /control |
| SPI 提供与消费 | 未实测 | 代码扫描未发现 SPI 索引与 Spi 注解（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-control-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`ControlAutoConfiguration` 全文与 imports 单行实测；`temp/module-quality-report.txt`）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`ControlAutoConfiguration`（imports 单行；Bean `webRtcServer` 在 `control.webrtc.port` 默认 10000 提供 `/webrtc`，`destroyMethod="stop"`）、`ControlController`、`ControlProperties`（`PREFIX` + `enabled/token`，端口/帧率数值在 Bean 方法内校验）。
- 当前有效口径：启用须同时满足 `PREFIX.enabled=true` 且令牌非空（自定义 `ControlEnabledCondition`，enabled 默认 false）；启动失败（端口占用）只记 ERROR 并让宿主继续启动，远控降级不可用。
- 易踩坑：§2「无总开关」为扫描误判——本模块无 `@ConditionalOnProperty` 行，开关在自定义 Condition 里，grep 注解数不能判装配；令牌仅空白即整模块不装配且 Bean 方法仍会抛 `IllegalStateException`，双保险不可去掉其一。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 与 §7 四槽（证据：`ControlAutoConfiguration.java` 全文与 imports 单行实测）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
