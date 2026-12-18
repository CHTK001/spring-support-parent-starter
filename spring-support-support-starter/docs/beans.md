# spring-support-support-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `supportPayloadStore` | `SupportPayloadStore` | SupportAutoConfiguration | — | spring-support-support-starter/src/main/java/com/chua/starter/support/support/config/SupportAutoConfiguration.java:52 |
| `supportAuthenticator` | `SupportAuthenticator` | SupportAutoConfiguration | — | spring-support-support-starter/src/main/java/com/chua/starter/support/support/config/SupportAutoConfiguration.java:97 |
| `supportTcpServer` | `JdkTcpServer` | SupportAutoConfiguration | — | spring-support-support-starter/src/main/java/com/chua/starter/support/support/config/SupportAutoConfiguration.java:113 |
| `supportObjectClient` | `SupportObjectClient` | SupportAutoConfiguration | — | spring-support-support-starter/src/main/java/com/chua/starter/support/support/config/SupportAutoConfiguration.java:143 |
| `supportObjectHolders` | `Map<String, SupportObjectHolder>` | SupportAutoConfiguration | — | spring-support-support-starter/src/main/java/com/chua/starter/support/support/config/SupportAutoConfiguration.java:187 |
| `supportObjectStatusQuery` | `SupportObjectStatusQuery` | SupportAutoConfiguration | — | spring-support-support-starter/src/main/java/com/chua/starter/support/support/config/SupportAutoConfiguration.java:206 |

共 **6** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
