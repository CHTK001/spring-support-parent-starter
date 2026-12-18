模块：spring-support-pay-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-pay-starter｜构建：pom.xml｜最后更新：2026-12-16

## 1. 模块说明

- 一句话定位：支付渠道 SPI 的 Spring 封装层，把 utils 层「支付通道 SPI 目录」装配成一个宿主可注入的门面（`PaymentChannelFacade`）。
- 依赖方向：上游（本模块依赖）`spring-support-common-starter`、`utils-support-pay-starter`；下游：任何需要发起收单的宿主（宿主 POM 声明即可）。
- 边界：归属本模块的是 Spring 装配与门面委托；不归属：渠道协议实现（在 `utils-support-pay-*-starter`）、订单/余额/渠道台账业务（在 `spring-api-support-common-payment-starter`）。
- 装配入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `com.chua.starter.pay.support.configuration.PayChannelConfiguration`（`@ConditionalOnMissingBean` 注册门面）。
- 协作契约（与相邻模块）：入参 `PaymentChannelConfig` + 请求 record，出参结果 record；配置由业务模块从自身台账组装后传入，本模块不存取配置。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| 门面 Bean 自动装配 | 支持 | `PayChannelConfiguration` + imports 文件；`target/classes` 内两文件均存在 |
| 能力判定（给界面展示支持情况） | 支持 | `PaymentChannelFacade#supports` 委托 `PaymentChannels.supports` |
| 收单四件套 + 扫码委托 | 支持 | `pay/query/close/refund/queryRefund/qrcode` 全部委托 utils SPI |
| 按别名取实现 | 支持 | `byName` 委托 `PaymentChannels.get`，未注册抛明确异常 |
| 渠道协议实现 | 不支持 | 设计排除：协议在 `utils-support-pay-{wechat,alipay,unionpay,jdpay,paypal,qq}-starter` |
| 订单/余额/台账业务 | 不支持 | 设计排除：属 `spring-api-support-common-payment-starter` |
| 真实资金链路 | 未实测 | 凭据前置；本模块只做装配，实测跟随各渠道 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| `com.chua.payment.spi.PaymentChannel`（消费） | wx/wechat、ali/alipay、unionpay/union、jd/jdpay、paypal、qq/qqpay、wallet | 见各 utils 渠道模块 | utils-support-pay-* | 支持 | 门面经 `PaymentChannels` 取用；SPI 目录探针 `PASS=16/16`、`IMPL_LOADED=7/7` |
| 本模块自提供 SPI | - | - | spring-support-pay-starter | 不支持 | 本模块不注册任何 SPI 实现，只装配门面 Bean |

## 4. 任务：已完成

- ~~新建 spring-support 支付封装层并接入本地仓~~（2026-12-16，证据：`mvn -o plan compile` EXIT=0 与 `install` EXIT=0；`target/classes` 含 `PaymentChannelFacade.class` 与 imports 文件；本地仓 `com/chua/spring-support-pay-starter/4.0.0.51`）

## 5. 任务：进行中

- 暂无

## 6. 任务：未完成

- 宿主接线未做：payment 模块目前直接用自身 `PaymentChannelBridge`，尚未改为注入本门面（改造会与钱包下沉同批进行，见 `docs/WALLET-DOWN-MIGRATION.md`）。
- 门面单测未落库（原因：本轮以 SPI 目录探针代替；补测需在 spring-support 引入测试依赖并跑真实上下文）。

## 7. 上下文说明（大任务后必更新）

- 关键类/入口：`PaymentChannelFacade`（门面）、`PayChannelConfiguration`（装配）。
- 当前有效口径：本模块只允许做「Spring 装配 + 委托」，出现任何渠道协议、台账、订单状态即违反 R1/R3。
- 易踩坑：imports 文件名必须是 `org.springframework.boot.autoconfigure.AutoConfiguration.imports`，写成 `EnableAutoConfiguration.imports` 会整份静默失效；`utils-support-pay-starter` 的版本只在根 POM `dependencyManagement` 管理（`${utils.version}`）。
- 最近一次大任务结论：支付 SPI 已下沉 utils 并六渠道实现；本模块补上 Spring 装配层；钱包动账下沉的迁移清单见同模块 `docs/WALLET-DOWN-MIGRATION.md`（分三批，禁止半迁移）。
- 扩展文档（本模块，自动生成）：[`docs/architecture.md`](architecture.md)（架构图 + 使用流程）、[`docs/dependencies.md`](dependencies.md)（上游/下游/外部 starter）、[`docs/annotations.md`](annotations.md)（注解清单与用法）、[`docs/configuration.md`](configuration.md)（`@ConfigurationProperties` 全量字段）、[`docs/beans.md`](beans.md)（`@Bean` 清单与条件）
