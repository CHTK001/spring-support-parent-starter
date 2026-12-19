# spring-support-lowcode-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `lowcodePageStore` | `LowcodePageStore` | LowcodeAutoConfiguration | `@ConditionalOnMissingBean(LowcodePageStore.class)`<br>`@ConditionalOnSingleCandidate(DataSource.class)` | spring-support-lowcode-starter/src/main/java/com/chua/starter/lowcode/configuration/LowcodeAutoConfiguration.java:44 |
| `lowcodePageService` | `LowcodePageService` | LowcodeAutoConfiguration | `@ConditionalOnMissingBean(LowcodePageService.class)`<br>`@ConditionalOnSingleCandidate(DataSource.class)` | spring-support-lowcode-starter/src/main/java/com/chua/starter/lowcode/configuration/LowcodeAutoConfiguration.java:59 |
| `lowcodePageController` | `LowcodePageController` | LowcodeAutoConfiguration | `@ConditionalOnMissingBean(LowcodePageController.class)`<br>`@ConditionalOnSingleCandidate(DataSource.class)` | spring-support-lowcode-starter/src/main/java/com/chua/starter/lowcode/configuration/LowcodeAutoConfiguration.java:76 |

共 **3** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
