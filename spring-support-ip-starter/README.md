# spring-support-ip-starter

IP 转物理地址（归属地）starter：把「IP → 国家/省/市/运营商」的解析收敛成**一套内部服务 + 一个公共端点**，日志、登录审计、用户注册、AI 用量与前端 `ReIpText` 共用同一份解析器、同一份结果缓存和同一条异步链路。在 spring-support 体系中它是「平台可选增强」共享库：任意 Servlet Web 宿主引入即生效，**默认 ip2region 解析器与 11MB 离线库（`ip2region.xdb`）已内置**，开箱即用，无需再依赖 `utils-support-resource-ip2region`；要换 geoip2 等其它数据源时由宿主另装对应 `IpPosition` SPI starter 并改 `plugin.ip.ip-type`。

本模块合并了原先分散在两处的实现——`spring-support-common-starter` 的 `IptablesService.transferAddress`（审计/落库用 `GeoCity`）与 `spring-support-datasearch-starter` 的 `IpLookupDataService.lookup`（前端契约 `IpLookupVO`）——两者此后只保留这里的一份，禁止再分叉。

## 1. 架构图

```mermaid
flowchart TB
    subgraph HOST["宿主应用（Servlet Web：system / ai / oauth / monitor 等业务层服务）"]
        CALLER["调用方：SysUserServiceImpl / SysUserLogServiceImpl<br/>VerifiedPhoneIdentityService / SysAiUsageServiceImpl / LoginAuthorization"]
        FE["前端 ReIpText（顶栏与日志详情 IP 提示）"]
    end
    subgraph MOD["spring-support-ip-starter（本模块，spring 层共享库）"]
        CFG["IpAutoConfiguration<br/>@AutoConfiguration，2 个 @Bean"]
        CTRL["IpLookupV2Controller<br/>GET /v2/ip/lookup（@TokenForIgnore）"]
        SVC["IpResolveService（门户接口）<br/>transferAddress / lookup + 两个异步入口"]
        IMPL["IpResolveServiceImpl<br/>懒加载解析器 + 有界缓存 + 守护线程池 + 同 IP 合并"]
        CFG --> CTRL --> SVC
        CFG --> IMPL -.->|"implements"| SVC
    end
    subgraph UTILS["utils 层：解析器 SPI 契约与实现"]
        SPI["IpPosition SPI<br/>@SpiDefault=NONE 空实现"]
        IMPL1["Ip2regionIpPosition（本模块传递引入，内置 ip2region.xdb）"]
        IMPL2["GeoIp2IpPosition（宿主可选）"]
    end
    FE -->|"HTTP /v2/ip/lookup?ip="| CTRL
    CALLER -->|"注入 IpResolveService"| SVC
    IMPL -->|"ServiceProvider.of(IpPosition)<br/>getNewExtension(type, GeoSetting)"| SPI
    SPI -.-> IMPL1
    SPI -.-> IMPL2
```

放在 spring 层的原因：这套能力是平台可选增强，spring 层与 api 层的宿主都可能要，而 spring 层不得反向依赖 api 层，故下沉为共享库。api 业务层只注入 `IpResolveService` 契约，不接触 `IpPosition`。

内部分层：**自动装配**（`IpAutoConfiguration`）→ **接入层**（`IpLookupV2Controller`，只做参数接收与 `ReturnResult` 包装）→ **服务层**（`IpResolveService` / `IpResolveServiceImpl`，承载懒加载、缓存、线程池、并发合并与 SPI 兜底）→ **SPI 数据源层**（`IpPosition`，由 utils 各 starter 按需提供）。

## 2. 核心流程图

```mermaid
flowchart TB
    R["GET /v2/ip/lookup?ip=114.114.114.114"] --> C["IpLookupV2Controller#lookup"]
    C --> N{"enable=true 且 IP 合法？"}
    N -->|否| ERR["返回 null → ReturnResult.error<br/>（未启用 / 地址不合法 / 无数据源）"]
    N -->|是| CA{"进程内缓存命中？"}
    CA -->|是| VO["组装 IpLookupVO → ReturnResult.ok"]
    CA -->|否| IF{"inFlight 里已有同一 IP？"}
    IF -->|是| WAIT["复用同一个 CompletableFuture"]
    IF -->|否| POOL["提交到 ip-resolve-N 守护线程池"]
    POOL --> POS{"解析器已构造？"}
    POS -->|否| BUILD["ServiceProvider.of(IpPosition)<br/>按 plugin.ip.ip-type 取，未命中扫 collect()<br/>排除 @SpiDefault=NONE 空实现"]
    POS -->|是| Q["IpPosition#getCity(ip)"]
    BUILD --> Q
    Q --> PUT["写缓存（含 GeoCity.EMPTY，避免反复穿透）"]
    PUT --> WAIT
    WAIT --> TO{"调用方等待是否超过<br/>plugin.ip.resolve-timeout-millis？"}
    TO -->|超时| ERR2["ReturnResult.error：解析不可用或超时"]
    TO -->|拿到结果| VO
```

服务端的异步入口（`transferAddressAsync` / `lookupAsync`）走同一套 `resolveAsync`，区别只在于**不让调用方线程等待**：返回的 `CompletableFuture` 在解析线程完成时结束，异常与超时都以失败结果（而不是抛出）收口。

## 3. 能力清单

| 能力域 | 关键类 | 入口/触发方式 |
|---|---|---|
| 自动装配 | `IpAutoConfiguration` | `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`；2 个 `@Bean` + `@EnableConfigurationProperties(IpProperties.class)`，详见 `docs/beans.md` |
| 归属地查询端点 | `IpLookupV2Controller`（Bean `ipLookupV2Controller`，仅 Servlet Web 宿主） | `GET /v2/ip/lookup?ip=1.2.3.4`（参数可选，匿名） |
| 统一解析服务 Bean | `IpResolveService` / `IpResolveServiceImpl`（Bean `ipResolveService`） | 调用方直接注入 `IpResolveService`，不接触 `IpPosition` |
| 审计/落库解析 | `IpResolveService#transferAddress` | 返回 `ReturnResult<GeoCity>`（`ok` / `illegal` / `error` 三态） |
| 前端契约解析 | `IpResolveService#lookup` | 返回 `IpLookupVO`（查不到为 `null`，由端点给出失败码） |
| 真正非阻塞 | `IpResolveService#transferAddressAsync` / `lookupAsync` | 调用即返回 `CompletableFuture`，异常与超时以失败结果结束 |
| 解析器懒加载 | `IpResolveServiceImpl#position` | 首次请求（或 `warm-on-startup=true` 时的后台预热）才构造 |
| 结果缓存 | `IpResolveServiceImpl#cacheGet/cachePut` | 进程内有界缓存，上限 `plugin.ip.cache-size` |
| 并发合并 | `IpResolveServiceImpl#resolveAsync` | 同 IP 并发只解析一次（`inFlight` 的 `putIfAbsent`） |
| 配置属性 Bean | `IpProperties` | `plugin.ip.*`，见第 4 节与 `docs/configuration.md` |
| 内置默认数据源 | `ip2region.xdb` + `utils-support-ip2region-starter` | 随本模块打包，宿主零配置即可解析 `114.114.114.114 → 中国|江苏省|南京市` |

**提供的 Spring Bean（共 2 个）**：

| Bean 名称 | 类型 | 条件 |
|---|---|---|
| `ipResolveService` | `IpResolveService` | `@ConditionalOnMissingBean` |
| `ipLookupV2Controller` | `IpLookupV2Controller` | `@ConditionalOnMissingBean` + `@ConditionalOnWebApplication(SERVLET)` |

两者均**不按 `plugin.ip.enable` 条件注册**：关闭开关时服务与端点仍在容器里，由 `IpResolveService` 返回可读的「未启用」失败，避免调用方因缺 Bean 启动失败；宿主要自定义实现时自建同类型 Bean 或 `@Primary` 即覆盖。

## 4. 配置

前缀 `plugin.ip`，全部有默认值，最小配置即「引入依赖即可用」：

| 配置项 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `plugin.ip.enable` | `boolean` | `true` | 运行期开关（**不是 Bean 条件**）：`false` 时服务与端点仍在容器里，直接返回「未启用」失败，避免调用方因缺 Bean 启动失败 |
| `plugin.ip.ip-type` | `String` | `ip2region` | 按名取 `IpPosition` 实现；未命中时回落到 `collect()` 扫任一真实实现 |
| `plugin.ip.database-file` | `String` | 空串 | 离线库路径；空串表示用本模块内置的 `classpath:ip2region.xdb`（ip2region 解析器只接受 `.xdb` 结尾的值，其余回落内置库） |
| `plugin.ip.license-key` | `String` | 空串 | GeoIP2 等需要许可证的数据库密钥 |
| `plugin.ip.cache-size` | `int` | `2048` | 进程内结果缓存上限；`<= 0` 关闭缓存 |
| `plugin.ip.resolve-timeout-millis` | `long` | `3000` | 单次解析的等待上限；下限 `200`（再短只会制造假超时） |
| `plugin.ip.threads` | `int` | `2` | 解析守护线程数（`ip-resolve-N`），不抢占宿主业务线程 |
| `plugin.ip.warm-on-startup` | `boolean` | `false` | 启动后在后台预热解析器；只提交任务，不阻塞 `ApplicationReady` |

```yaml
plugin:
  ip:
    enable: true
    ip-type: ip2region        # 或 geoip2
    database-file: classpath:ip2region.xdb
    cache-size: 2048
    resolve-timeout-millis: 3000
    threads: 2
    warm-on-startup: false    # 首个请求才读库；对启动时间敏感的服务保持 false
```

## 5. 使用

宿主只要引入本模块，不需要写任何装配代码、也不需要再引 resource jar：

```xml
<!-- 本模块：统一解析服务 + /v2/ip/lookup + 内置 ip2region 解析器与 xdb 离线库 -->
<dependency>
    <groupId>com.chua</groupId>
    <artifactId>spring-support-ip-starter</artifactId>
</dependency>
```

要换用 geoip2 时，宿主另装 `utils-support-geoip2-starter` 并设 `plugin.ip.ip-type=geoip2`（以及对应的 mmdb 库）。

调用方只注入门户接口：

```java
@Service
@RequiredArgsConstructor
public class SysUserLogServiceImpl {
    private final IpResolveService ipResolveService;

    void record(String loginIp) {
        ReturnResult<GeoCity> result = ipResolveService.transferAddress(loginIp);
        String city = result.isOk() ? result.getData().getCity() : "";
        // ...
    }
}
```

前端（`@repo/ui` 的 `ReIpText`）直接打端点：

```bash
curl -s "http://localhost:8080/v2/ip/lookup?ip=114.114.114.114"
# {"code":"00000","success":true,"data":{"ip":"114.114.114.114","country":"中国","province":"江苏省","city":"南京市","isp":"中国电信", ...}}
```

出参 `IpLookupVO` 的字段与前端读取一一对应：`ip / country / province / city / isp / latitude / longitude / postal / timeZone`。字段全部可为空——内网地址与未收录地址在数据源侧就是空串，前端跳过空值，本模块**不填「未知」**（否则「无归属地」与「归属地叫未知」无法区分）。

## 6. 生产注意事项

1. **匿名暴露面**：`/v2/ip/lookup` 标注 `@TokenForIgnore`（登录前的操作日志、会话详情里也要显示 IP 提示），不做登录鉴权。若网关侧要收敛，请自行加 IP 白名单 / 限流。
2. **失败语义**：解析不可用时返回 HTTP 200 + `ReturnResult.error` 失败码，不是 4xx/5xx；调用方必须判业务码。`transferAddress` 的三种态分别是 `ok`（成功，可能携带 `GeoCity.EMPTY`）、`illegal`（地址空或非法）、`error`（未启用 / 无数据源 / 超时 / 解析异常）。
3. **启动开销**：解析器默认懒加载，启动阶段不读库；`warm-on-startup=true` 也只提交后台任务。对启动时间敏感的服务保持 `false`。
4. **线程与等待**：解析在模块自带的守护线程池上执行，`threads` 默认 2。顶栏 IP 提示常被多个组件同时渲染，同一 IP 的并发请求会被合并，不会各查一遍库。
5. **缓存口径**：进程内有界缓存（`plugin.ip.cache-size`，满后整表清空，与旧实现同口径）。IP 归属地几乎不变，不需要 Redis 级缓存；**不再依赖 `redis-cache-600` 缓存管理器**——宿主没有该缓存管理器时旧实现一次查询就抛 `Cannot find cache named`。
6. **关闭要成套**：`plugin.ip.enable=false` 后服务与端点仍在容器里（避免调用方缺 Bean），但所有查询返回「未启用」。若要彻底不暴露端点，由宿主用 `@ConditionalOnProperty` 自行包一层。
7. **Bean 覆盖即退让**：两个自动配置 Bean 都带 `@ConditionalOnMissingBean`，宿主自建同类型 `IpResolveService` / `IpLookupV2Controller` 时本模块对应 Bean 自动让位。

## 7. 与相邻模块的取舍

- **只要解析、不要 HTTP 契约** → 只依赖本模块并注入 `IpResolveService`，不需要 `IpLookupV2Controller` 的时候由宿主排除端点 Bean。
- **IP 黑白名单** → 不属本模块，见 `spring-api-support-common-system-starter` 的 `/v2/policy/ip-bw/**`。
- **天气 / 定位 / 台风 / 汇率 / 节假日** → 属 `spring-support-datasearch-starter`；它的 `/v2/ip/lookup` 已迁到本模块，两侧不再重叠。
- **数据源实现** → 本模块内置默认 `ip2region` 实现与 `ip2region.xdb` 库；宿主只有在改用 geoip2 / qqwry 时才按 `plugin.ip.ip-type` 另装对应 starter 与库文件。

## 8. 文档索引

| 文档 | 内容 |
| --- | --- |
| `docs/MODULE.md` | 模块说明、功能矩阵、SPI 矩阵、任务三段与上下文口径 |
| `docs/beans.md` | 2 个 `@Bean` 清单、条件与覆盖语义 |
| `docs/configuration.md` | `IpProperties` 全部 `plugin.ip.*` 配置项与默认值 |
| `docs/annotations.md` | 注解统计与使用流程 |
| `docs/architecture.md` | 自动装配、端点表、服务层、资源与 SPI 分层 |
| `docs/dependencies.md` | 上下游依赖、内置资源与边界 |

## 9. 常见问题

**Q1：端点一直返回「无可用 IP 归属地数据源」？**
正常情况下不会发生：本模块已内置 `ip2region.xdb` 与 `utils-support-ip2region-starter`。若出现，多半是宿主排除/覆盖了这两个依赖，或 `plugin.ip.enable=false`；先查启动日志的 `[ip] 无可用 IP 归属地数据源` 一行。本模块只在启动日志里 WARN 一次，不会反复刷屏。

**Q2：配了 `plugin.ip.ip-type=geoip2` 却仍按 ip2region 查？**
两种可能：① 没装 geoip2 实现依赖；② 装的是默认空实现（`IpPosition.NONE`）。本模块会排除 `NONE` 并扫 `collect()` 找任一真实实现，启动日志会打「改用可用解析器」。

**Q3：第一次查归属地很慢，后面很快？**
解析器首次构造要读整份离线库，这是懒加载的代价。对冷启动体验敏感的服务可开 `plugin.ip.warm-on-startup=true`（后台预热，不拖慢启动）。

**Q4：`transferAddress` 返回 `ok` 但 `GeoCity` 是空的？**
内网地址、保留地址、数据源未收录的地址都属于这种情况：`ok` 表示「查过了，没有归属地」，`GeoCity.EMPTY` 与 `null` 语义不同。调用方按空串处理即可。

**Q5：宿主里还有旧的 `IptablesService` / `IpLookupDataService` Bean？**
这两个接口已随本次合并删除。旧实现残留会导致启动期 `ClassNotFoundException`，需要从宿主里删掉对应装配代码，改为注入 `IpResolveService`。
