# spring-support-ip-starter · 注解说明与使用流程

> 从本模块 `src/main/java` 源码统计（2026-12-23）：只列实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@AutoConfiguration` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/configuration/IpAutoConfiguration.java:31` |
| `@EnableConfigurationProperties` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/configuration/IpAutoConfiguration.java:32` |
| `@Bean` | 2 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/configuration/IpAutoConfiguration.java:41`<br>`spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/configuration/IpAutoConfiguration.java:53` |
| `@ConditionalOnMissingBean` | 2 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/configuration/IpAutoConfiguration.java:42`<br>`spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/configuration/IpAutoConfiguration.java:54` |
| `@ConditionalOnWebApplication` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/configuration/IpAutoConfiguration.java:55` |
| `@ConfigurationProperties` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/properties/IpProperties.java:29` |
| `@RestController` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:33` |
| `@RequestMapping` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:34` |
| `@GetMapping` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:52` |
| `@RequestParam` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:53` |
| `@TokenForIgnore` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:51` |
| `@Tag` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:32` |
| `@Operation` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:49` |
| `@Parameter` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:50` |
| `@Schema` | 10 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/vo/IpLookupVO.java:24` |
| `@Slf4j` | 2 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/service/impl/IpResolveServiceImpl.java:55`<br>`spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:31` |
| `@RequiredArgsConstructor` | 1 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/controller/IpLookupV2Controller.java:35` |
| `@Override` | 6 | `spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/service/impl/IpResolveServiceImpl.java` |

> 本模块不提供 `@Spi` 实现（消费 `utils` 的 `IpPosition` SPI）；`META-INF/extensions` 无本模块条目，默认 `ip2region` 实现由 `utils-support-ip2region-starter` 提供。

## 使用流程（按注解）

### `@AutoConfiguration` / `@Bean`

1. `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 指向 `IpAutoConfiguration`。
2. 宿主引入本 starter 即注册 `IpResolveService` 与（Servlet Web 下）`IpLookupV2Controller`，零装配代码。
3. 宿主要覆盖时自建同类型 `@Bean` 或 `@Primary`，本模块 `@ConditionalOnMissingBean` 自动让位。

### `@ConfigurationProperties`

1. 前缀 `plugin.ip`，由 `@EnableConfigurationProperties(IpProperties.class)` 注册。
2. 全部属性有默认值，最小配置即引入依赖；详见 `docs/configuration.md`。

### `@RestController` / `@TokenForIgnore`

1. 端点 `GET /v2/ip/lookup?ip=`，由 `@Bean` 直接注册，不依赖宿主组件扫描。
2. `@TokenForIgnore` 允许登录前访问（操作日志/会话详情里的 IP 提示）；参数可选，HEAD 探测也能命中映射。
3. 鉴权用 `@TokenForIgnore` / `@Permission` 二选一，不留裸端点。
