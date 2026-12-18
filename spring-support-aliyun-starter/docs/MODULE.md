模块：spring-support-aliyun-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-aliyun-starter｜构建：pom.xml｜最后更新：2026-12-14

## 1. 模块说明

- 一句话定位：阿里云支付宝客户端装配与用户信息 SPI 提供（`AliyunConfiguration` + `AlipayUserInfoService`）。
- 依赖方向：上游以本模块配置绑定为准（`AliyunAlipayProperties`，前缀见类常量）；下游：配置了 `plugin.aliyun.alipay.app-id` 的宿主获得支付宝客户端 Bean。
- 边界：归属本模块的是支付宝客户端工厂与用户信息服务；支付渠道契约与收银业务归 `spring-api-support-common-payment-starter`（本仓不持有，见 R1/R2）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记 `com.chua.starter.aliyun.support.AliyunConfiguration`（单行，实测）；`@EnableConfigurationProperties(AliyunAlipayProperties.class)`。
- 协作契约（与相邻模块）：OAuth 用户服务经 SPI 索引 `META-INF/extensions/com.chua.starter.oauth.client.support.user.UserInfoService` 提供 `AlipayUserInfoService`（裸 FQN 登记）；支付宝客户端走 `AliyunAlipayClientFactory`。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 装配门控（凭据） | 支持 | `plugin.aliyun.alipay.app-id` 存在即装配 `alipayClient`（2026-12-16 起取代 `enabled` 开关） |
| SPI 提供（索引文件 user×1) | 支持 | META-INF/extensions 索引登记，按名/默认取用 |
| 模块文档 | 支持 | README.md + docs/MODULE.md（本矩阵） |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| user | - | AlipayUserInfoService | spring-support-aliyun-starter | 支持 | 索引文件 META-INF/extensions/com.chua.starter.oauth.client.support.user |

## 4. 任务：已完成

- ~~补齐能力矩阵与开关清单~~（2026-12-14，证据：代码扫描 ConditionalOnProperty/@RequestMapping/SPI 索引）
- ~~§7 空槽随质量审计补齐~~（2026-12-14，证据：`AliyunConfiguration`/`AliyunAlipayProperties` 源码与 imports/SPI 索引实测；`temp/module-quality-report.txt`）
- ~~`AlipayClient` 装配改凭据门控~~（2026-12-16，证据：`AliyunConfiguration#alipayClient` 条件改为 `plugin.aliyun.alipay.app-id` 存在即装配，`enabled`/`enable` 退化为兼容字段；README 四处与属性 javadoc 同步）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 矩阵行为运行时结论需真实链路复验（原因：矩阵按代码扫描填充；前置：启宿主真实调用）

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`AliyunConfiguration`（imports 单行；`@ConditionalOnProperty(prefix="plugin.aliyun.alipay", name="enabled", havingValue="true")` 在 L46）、`AliyunAlipayProperties`（`@ConfigurationProperties(prefix = PREFIX, ignoreInvalidFields=true)`）、`AliyunAlipayClientFactory`、`AlipayUserInfoService`（SPI 索引裸 FQN）。
- 当前有效口径：`alipayClient` Bean 由凭据门控——配置 `plugin.aliyun.alipay.app-id` 才装配，`enabled`/`enable` 已不参与门控（保留字段仅为兼容旧 yaml）；SPI 用户信息服务与环境门控无关（配置类注释明示 `AliyunAlipayGateway` SPI 调用不受门控限制）。
- 易踩坑：索引行是裸 FQN 无别名，按名取用走默认实现路径时须核可达性（见 SPI 口径）；`ignoreInvalidFields=true` 会吞配置绑定错误，排查时先看日志 WARN 而非只看 Bean 是否缺失。
- 最近一次大任务结论：2026-12-14 质量审计补齐 §1 与 §7 四槽（证据：`AliyunConfiguration.java` L20/L46、imports 单行、SPI 索引单行实测）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
