# spring-support-ip-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类的 `@Bean` 方法抽取（2026-12-23）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `ipResolveService` | `IpResolveService` | `IpAutoConfiguration` | `@ConditionalOnMissingBean` | spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/configuration/IpAutoConfiguration.java:41 |
| `ipLookupV2Controller` | `IpLookupV2Controller` | `IpAutoConfiguration` | `@ConditionalOnMissingBean`、`@ConditionalOnWebApplication(type = SERVLET)` | spring-support-ip-starter/src/main/java/com/chua/starter/ip/support/configuration/IpAutoConfiguration.java:53 |

共 **2** 个 `@Bean`（另有 `@EnableConfigurationProperties(IpProperties.class)` 注册配置属性 Bean `plugin.ip-...IpProperties`）。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。

**覆盖语义**：两个 Bean 都带 `@ConditionalOnMissingBean`，宿主自建同类型 Bean（或 `@Primary`）时自动让位；`plugin.ip.enable=false` **不影响** Bean 注册，只改变服务运行期行为（直接返回「未启用」失败），避免调用方因缺 Bean 启动失败。
