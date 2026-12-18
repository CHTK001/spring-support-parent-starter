模块：spring-support-logger-skywalking-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-logger-skywalking-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：
- 依赖方向：上游（本模块依赖）／下游（依赖本模块）
- 边界：归属本模块的业务／不归属（见规则.md R1/R2）
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（类名以模块资源为准）
- 协作契约（与相邻模块）：

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| OAP 地址桥接（`plugin.logger.skywalking.*` → 进程级 `SkywalkingSettings`） | 支持 | 缺省装配（2026-12-16 起无 `@ConditionalOnProperty` 门控），`url` 缺省 `http://127.0.0.1:12800` 可覆盖；本机无 OAP 只影响查询降级 |
| SPI 提供与消费 | 不支持 | 代码扫描未发现 SPI 索引与 `@Spi`（见 §3） |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| 本模块无 SPI 提供与消费 | - | - | spring-support-logger-skywalking-starter | 未实测 | 代码扫描：无 META-INF/extensions 索引、无 @Spi 注解 |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~按「依赖即开启」口径改缺省值~~（2026-12-16，证据：`LoggerSkywalkingProperties.url` 缺省 `http://127.0.0.1:12800`、自动配置移除 `@ConditionalOnProperty` 与对应 import；本机无 OAP 只降级查询）

## 5. 任务：进行中

- README 按源码完善（2026-12-15 开始）：键存在门控已由默认地址取代，待同步 README 开关表后回写 §4。

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`LoggerSkywalkingProperties`（`plugin.logger.skywalking.url/username/password/timeout`）、`LoggerSkywalkingAutoConfiguration`（启动期把配置写进 utils 的 `SkywalkingSettings`）。
- 当前有效口径：缺省装配，地址缺省 `http://127.0.0.1:12800`；本机没有 OAP 时只影响 OAP 查询降级，不影响应用启动，也不再需要写 `url` 才生效。
- 易踩坑：本 Bean 声明在 utils `SkywalkingAutoConfiguration` 之后，同名项以本模块为准；若同时配了 utils 的 `skywalking.*`，排查顺序是先看本模块默认值是否覆盖了期望地址。
- 最近一次大任务结论：2026-12-16 按「依赖即开启」口径改缺省地址并移除条件门控（`docs/MODULE.md -Verify pass=1`）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
