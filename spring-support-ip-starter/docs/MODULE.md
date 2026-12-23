模块：spring-support-ip-starter｜仓库：spring-support-parent-starter｜路径：spring-support-parent-starter/spring-support-ip-starter｜构建：pom.xml｜最后更新：2026-12-23

## 1. 模块说明

IP 转物理地址（归属地）的**唯一实现**：把原先分散在两处的 IP 归属地能力（`spring-support-common-starter` 的 `IptablesService.transferAddress` 与 `spring-support-datasearch-starter` 的 `IpLookupDataService.lookup`）合并成一套内部服务 `IpResolveService`，日志、登录审计、用户注册、AI 用量与 `GET /v2/ip/lookup` 共用同一个解析器、同一份结果缓存与同一条异步链路。

- **上游**：`spring-support-common-starter`（`@TokenForIgnore` 等平台注解契约）、`utils-support-common-starter`（`IpPosition` / `GeoCity` / `GeoSetting` / `ServiceProvider` / `ReturnResult`）、`utils-support-ip2region-starter`（默认 `ip2region` 解析器实现，随本模块传递带入）、`spring-boot-autoconfigure`、`spring-boot-webmvc`、`spring-support-swagger-starter`（`provided`）。
- **下游**：`spring-api-support-common-system-starter`、`spring-api-support-common-ai-starter`、`spring-api-support-oauth-starter` 注入 `IpResolveService`；前端 `@repo/ui` 的 `ReIpText` 消费 `/v2/ip/lookup`。
- **边界**：本模块只做「IP → 地理信息」的解析、缓存与端点，不持有任何业务表、不做 IP 黑白名单（归 common-system 的 `/v2/policy/ip-bw/**`）。默认解析器实现 `utils-support-ip2region-starter` 与离线库 `ip2region.xdb`（11MB，来自 `utils-support-resource-ip2region`）已内置，宿主引入即开箱即用、不再依赖 resource jar；改用 geoip2 / qqwry 时才由宿主另装对应 `IpPosition` SPI starter 并设 `plugin.ip.ip-type`。
- **装配入口**：`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` → `com.chua.starter.ip.support.configuration.IpAutoConfiguration`，提供 2 个 `@Bean`（`ipResolveService`、`ipLookupV2Controller`）+ `@EnableConfigurationProperties(IpProperties.class)`，详见 `docs/beans.md`。
- **协作契约**：`IpResolveService`（`transferAddress` / `lookup` + 两个异步入口）。调用方只注入该接口，不接触 `IpPosition`。

**为什么不按 `plugin.ip.enable` 条件注册 Bean**：关闭开关时服务与端点仍在容器里，由 `IpResolveService` 直接返回可读的「未启用」失败——否则调用方会在启动时因缺 Bean 失败。宿主要自定义实现时用同名 `@Bean` 或 `@Primary` 覆盖，本配置的 `@ConditionalOnMissingBean` 让位。

## 2. 功能矩阵

| 功能 | 状态 | 依据 |
| --- | --- | --- |
| `GET /v2/ip/lookup?ip=` 归属地查询（匿名，`@TokenForIgnore`） | 支持 | `IpLookupV2Controller#lookup`；字段与前端 `ReIpText` 一一对应 |
| `IpResolveService#transferAddress`（审计/落库用 `GeoCity`） | 支持 | `IpResolveServiceImpl#transferAddress`，`ReturnResult.ok/illegal/error` 三态 |
| `IpResolveService#lookup`（前端契约 `IpLookupVO`） | 支持 | `IpResolveServiceImpl#lookup`，查不到返回 `null` 由端点给出失败码 |
| 异步入口 `transferAddressAsync` / `lookupAsync` | 支持 | 返回 `CompletableFuture`，调用即返回，异常与超时以失败结果结束 |
| 解析器懒加载（首次使用才构造，启动不读库） | 支持 | `IpResolveServiceImpl#position` 双重检查 + `positionLoaded` 闩锁 |
| 后台预热（`plugin.ip.warm-on-startup=true`） | 支持 | `afterSingletonsInstantiated` 只提交任务，不阻塞 `ApplicationReady` |
| 异步执行 + 有界等待（`plugin.ip.resolve-timeout-millis`） | 支持 | 解析在独立守护线程池执行，调用方 `get(timeout)` 等待 |
| 同一 IP 并发请求合并为一次解析 | 支持 | `inFlight`（`ConcurrentHashMap` + `putIfAbsent`），任务结束按引用移除 |
| 进程内结果缓存（`plugin.ip.cache-size`，`<=0` 关闭） | 支持 | `cache` + `cacheGet/cachePut`；满后整表清空（与旧实现同口径） |
| 严格 IP 归一（单冒号剥端口、只接受合法 IPv4） | 支持 | `IpResolveServiceImpl#normalize`；IPv6/域名直接判不可解析，不多付一次查询 |
| SPI 默认空实现排除与兜底扫描 | 支持 | `isRealPosition` 判 `IpPosition.NONE`，再 `collect()` 取任一真实实现 |
| `plugin.ip.enable=false` 关闭解析并返回可读失败 | 支持 | `transferAddress` 返回 `error`，`lookup` 返回 `null`，端点文案明确「未启用」 |
| 宿主无数据源实现时给出可读失败（不伪造归属地） | 支持 | `createPosition` 返回 `null` → 端点 `无可用 IP 归属地数据源` |
| 依赖 `redis-cache-600` 缓存管理器 | 不支持 | 有意删除：宿主没有该缓存管理器时旧实现一次查询就抛 `Cannot find cache named`；现为进程内缓存 |
| 默认 ip2region 解析器 + 内置 `classpath:ip2region.xdb` | 支持 | `pom.xml` 依赖 `utils-support-ip2region-starter`；`src/main/resources/ip2region.xdb` 11MB（SHA256 `6307A969…F210`） |
| geoip2 / qqwry 备选实现 | 不支持 | 属宿主可选 `IpPosition` SPI starter；宿主另装并设 `plugin.ip.ip-type` 后方可切换 |
| IP 黑白名单策略 | 不支持 | 属 common-system 的 `/v2/policy/ip-bw/**`，不在本模块 |

## 3. SPI 支持矩阵

| SPI 接口 | 别名 | 实现类 | 所在模块 | 状态 | 依据 |
| --- | --- | --- | --- | --- | --- |
| `com.chua.common.support.network.ip.IpPosition`（消费，默认内置） | `ip2region` | `Ip2regionIpPosition` | `utils-support-ip2region-starter`（本模块传递引入） | 支持（消费） | `META-INF/extensions` 索引 `ip2region=...`；`src/main/resources/ip2region.xdb` 内置，开箱即用 |
| `com.chua.common.support.network.ip.IpPosition`（消费，备用） | `geoip2` 等 | `GeoLite2IpPosition` 等 | 宿主可选 `utils-support-geoip2-starter` 等 | 支持（消费） | `IpResolveServiceImpl#createPosition`；按 `plugin.ip.ip-type` 取，未命中回落 `collect()`；未装实现时降级为可读失败 |
| `com.chua.common.support.network.ip.IpPosition`（消费，默认空实现） | `none` | `NoneIpPosition` | `utils-support-common-starter` | 支持（消费，被排除） | `isRealPosition` 判 `IpPosition.NONE` 后继续扫描真实实现 |
| 本模块提供的 SPI 实现 | — | — | — | 不支持 | 本模块不注册任何 `@Spi` 实现，`META-INF/extensions` 无本模块条目 |

## 4. 任务：已完成

- ~~新建 `spring-support-ip-starter`：合并 `IptablesService`（common）与 `IpLookupDataService`（datasearch）为统一 `IpResolveService`~~（2026-12-22，证据：`mvn -o -q -pl spring-support-ip-starter compile` EXIT=0）
- ~~解析改为异步：守护线程池执行、同一 IP 并发合并、调用方有界等待~~（2026-12-22，证据：`IpResolveServiceImpl#resolveAsync` / `await`）
- ~~解析器懒加载 + 可选后台预热（不阻塞 `ApplicationReady`）~~（2026-12-22，证据：`position()` 双重检查 + `afterSingletonsInstantiated`）
- ~~去掉 `@Cacheable(cacheManager = "redis-cache-600")` 的硬依赖，改进程内有界缓存~~（2026-12-22，证据：`cacheGet/cachePut`）
- ~~删除旧实现：common 的 `IptablesService`/`IptablesServiceImpl`/`IpProperties` 与 `authService(IpProperties)` Bean；datasearch 的 `IpLookupDataService*`/`IpLookupVO`/`IpLookupV2Controller` 与两处 Bean 注册~~（2026-12-22，证据：全仓 `rg` 旧类名命中 0）
- ~~api 侧消费者切换到 `IpResolveService`：system（用户/日志/手机号注册）、ai（用量）、oauth（登录审计）~~（2026-12-22，证据：三个模块 `mvn -o -q compile` EXIT=0）
- ~~注册模块到 parent 根 POM 的 `<modules>` 与 `dependencyManagement`，并在 API 根 POM 补 `dependencyManagement`~~（2026-12-22，证据：`mvn -o -q install -pl spring-support-ip-starter` EXIT=0）
- ~~文档收口：datasearch README/docs（端点 7→6、Bean 11→9、`@TokenForIgnore` 7→6、`@Service` 5→4、删除 `IpLookupV2Controller`/`ipLookupDataService` 行与 `DatasearchConflictResolve`、`redis-cache-600` 说明）、common README/docs（删除 `IptablesService`/`IpProperties` 与 `@Service` 1 行）、api 侧 `SysIpController` javadoc 与 `system-starter` POM 注释改指向本模块~~（2026-12-22，证据：全仓 `rg` 仅剩本模块内对旧类名的历史说明）
- ~~补齐本模块 `README.md`（架构图 / 核心流程 / 能力清单 / 配置 / 使用 / 注意事项 / FAQ）~~（2026-12-22，证据：`README.md` 与 `docs/MODULE.md` 口径一致）
- ~~spring 仓三模块与 api 仓四模块全量编译~~（2026-12-22，证据：`mvn -o -q -DskipTests install` 两仓 EXIT=0；改动文件 19 个 BOM=0 / FFFD=0）
- ~~内置默认 ip2region 资源与解析器~~（2026-12-23，证据：`src/main/resources/ip2region.xdb` 11,114,380B SHA256 与 `utils-support-resource-ip2region` 一致；`pom.xml` 传递 `utils-support-ip2region-starter`；真实 `Ip2regionIpPosition` 查 `114.114.114.114` 返回归属地；见 §7）
- ~~补齐 docs 文档集（beans / configuration / annotations / architecture / dependencies）与 README 的 Bean 清单、文档索引~~（2026-12-23，证据：七章 + 5 份专项文档与源码注解/Bean/配置逐项核对）

## 5. 任务：进行中

（无）

## 6. 任务：未完成

- 前端 `apps/vue-support-ai-starter/app.yaml`（`ipLookup: false`）与 `vue-support-template-starter/app.yaml`（`ipLookup: false`）的**开关值**保持关闭：8787 的 AI 宿主与文档站宿主都还没引入本模块，打开只会让 `ReIpText` 每次渲染换来一次 404。注释已改指向本模块；等宿主引入 starter 后再把值改 `true`。

## 7. 上下文说明（大任务后必更新）

- **唯一门户**：`IpResolveService`。新增消费点一律注入它；不要再 `new` 解析器、不要再自建缓存。
- **两种出参形状别混**：落库/审计用 `transferAddress`（`ReturnResult<GeoCity>`，四项行政信息全空时仍是 `ok(EMPTY)`，与旧 `IptablesService` 一致）；前端用 `lookup`（`IpLookupVO`，四项全空返回 `null`）。
- **异步不等于无界**：同步入口按 `plugin.ip.resolve-timeout-millis`（下限 200ms）等待；超时返回可读失败且**不取消**在途任务（其它等待者仍需要结果，且首次解析要读整份 xdb）。
- **解析器构造发生在解析线程上**，不在 Tomcat 线程：首次查询会被库加载耗时影响，用 `warm-on-startup=true` 可提前消化。
- **不要重新引入 `redis-cache-600`**：这是旧实现的缺陷来源，IP 提示是弱依赖，缓存装配缺一块不该整块失败。
- **端点保持同步 MVC 签名**：改成异步 dispatch 会重入 `BotSniffFilter` / `OauthCsrfFilter` 链路，得不偿失。
- **部署**：本模块已内置 `ip2region.xdb`（11MB）并传递引入 `utils-support-ip2region-starter`，宿主零配置即可解析；切换 geoip2 时才由宿主另装实现与 mmdb。只有宿主排除了这两个内置依赖、或 `plugin.ip.enable=false` 时端点才返回可读失败。
- **文档集**：`README.md` 是总入口；`docs/beans.md`（2 个 Bean）、`docs/configuration.md`（`plugin.ip.*`）、`docs/annotations.md`、`docs/architecture.md`、`docs/dependencies.md` 与 `MODULE.md` 七章同口径，新增 Bean/配置/端点时同步更新。
