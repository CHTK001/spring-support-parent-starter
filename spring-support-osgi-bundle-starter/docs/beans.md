# spring-support-osgi-bundle-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `bundleManagerService` | `BundleManagerService` | BundleAutoConfiguration | — | spring-support-osgi-bundle-starter/src/main/java/com/chua/starter/bundle/configuration/BundleAutoConfiguration.java:46 |
| `bundleStartupProcessor` | `org.springframework.beans.factory.SmartInitializingSingleton` | BundleAutoConfiguration | — | spring-support-osgi-bundle-starter/src/main/java/com/chua/starter/bundle/configuration/BundleAutoConfiguration.java:68 |
| `bundleServiceInfoContributor` | `ServiceInfoContributor` | BundleAutoConfiguration | — | spring-support-osgi-bundle-starter/src/main/java/com/chua/starter/bundle/configuration/BundleAutoConfiguration.java:101 |

共 **3** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
