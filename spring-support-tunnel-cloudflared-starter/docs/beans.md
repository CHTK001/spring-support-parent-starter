# spring-support-tunnel-cloudflared-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `cloudflaredServiceInfoContributor` | `ServiceInfoContributor` | CloudflaredAutoConfiguration | — | spring-support-tunnel-cloudflared-starter/src/main/java/com/chua/starter/cloudflared/support/CloudflaredAutoConfiguration.java:227 |
| `cloudflaredTunnelProvider` | `CloudflaredTunnelProvider` | CloudflaredAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-tunnel-cloudflared-starter/src/main/java/com/chua/starter/cloudflared/support/CloudflaredAutoConfiguration.java:243 |

共 **2** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
