# spring-support-pay-starter

支付渠道 SPI 的 **Spring 封装层**：把 utils 层支付 SPI 目录装配成宿主可注入的门面。

## 它做什么

- 注册一个无状态 Bean：`PaymentChannelFacade`（`@AutoConfiguration` + `@ConditionalOnMissingBean`）。
- 提供按别名/类型取通道实现与收单四件套（支付、查单、关单、退款、退款查询、扫码）的统一入口。

## 它不做什么（边界）

- 不实现任何渠道协议（微信/支付宝/银联/京东/PayPal/QQ 的实现都在 `utils-support-pay-*-starter`）。
- 不持有订单、余额、渠道台账，不建表、不起定时任务、不注册 Controller。
- 不做配置存取：通道配置由业务模块从自己的台账组装成 `PaymentChannelConfig` 后传入。

## 依赖

- `spring-support-common-starter`：Spring 装配基础。
- `utils-support-pay-starter`：支付 SPI 契约与门户（纯 Java）。

## 用法

```java
@Autowired
private PaymentChannelFacade pay;

// 能力判定（可用于给用户展示「支持情况」）
boolean ok = pay.supports("WECHAT", "NATIVE");

// 发起支付（config 由业务侧台账组装）
PaymentResult result = pay.pay(config, request);
```

## 装配开关

无独立开关：宿主引入本 starter 即注册门面 Bean；不需要时移除依赖即可（门面本身无副作用）。
