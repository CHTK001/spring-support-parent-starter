# spring-support-tunnel-tailscale-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `tailscaleServiceInfoContributor` | `ServiceInfoContributor` | TailscaleAutoConfiguration | — | spring-support-tunnel-tailscale-starter/src/main/java/com/chua/starter/tailscale/support/TailscaleAutoConfiguration.java:224 |
| `tailscaleTunnelProvider` | `TailscaleTunnelProvider` | TailscaleAutoConfiguration | `@ConditionalOnMissingBean` | spring-support-tunnel-tailscale-starter/src/main/java/com/chua/starter/tailscale/support/TailscaleAutoConfiguration.java:240 |

共 **2** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
