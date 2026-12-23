# spring-support-ip-starter · 架构与端点

> 从源码抽取（2026-12-23）。

## 自动装配

- 入口：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `com.chua.starter.ip.support.configuration.IpAutoConfiguration`。
- 装配 2 个 `@Bean`（详见 `docs/beans.md`）；不按 `plugin.ip.enable` 条件注册，关闭时以可读失败响应。
- 依赖 `spring-support-common-starter` 的 `@TokenForIgnore` 契约，不引入完整 OAuth 客户端栈。

## 控制器表

| 控制器 | 基础路径 | 方法数 | 位置 |
| --- | --- | --- | --- |
| `IpLookupV2Controller` | `/v2/ip` | 1（`GET /lookup`） | spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java |

## 服务层

| 服务 | 实现 | 位置 |
| --- | --- | --- |
| `IpResolveService` | `IpResolveServiceImpl` | spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/service/impl/IpResolveServiceImpl.java |

## 资源与 SPI

| 资源/SPI | 说明 |
| --- | --- |
| `classpath:ip2region.xdb` | 11MB IPv4 离线归属地库，随本模块打包，SHA256 `6307A9696F5711F84BCB8B25F07894DE68A64A0ED4A1CC7E990562DD3084F210` |
| `com.chua.common.support.network.ip.IpPosition`（消费） | 默认按 `plugin.ip.ip-type=ip2region` 取 `Ip2regionIpPosition`（来自 `utils-support-ip2region-starter`），排除 `IpPosition.NONE` 空实现；未命中回落 `collect()` |

## 分层关系

```mermaid
flowchart TB
    AUTO["IpAutoConfiguration"] --> CTRL["IpLookupV2Controller (/v2/ip/lookup)"]
    AUTO --> SVC["IpResolveService / IpResolveServiceImpl"]
    CTRL --> SVC
    SVC --> CACHE["进程内有界缓存 + inFlight 并发合并"]
    SVC --> POOL["ip-resolve-N 守护线程池（懒加载解析器）"]
    POOL --> SPI["ServiceProvider.of(IpPosition)"]
    SPI --> XDB["Ip2regionIpPosition + classpath:ip2region.xdb（内置）"]
```
