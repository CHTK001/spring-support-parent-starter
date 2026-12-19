# spring-support-swagger-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `knife4jOpenAPI` | `OpenAPI` | Knife4jConfiguration | — | spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/Knife4jConfiguration.java:123 |
| `webEndpointServletHandlerMapping` | `WebMvcEndpointHandlerMapping` | Knife4jConfiguration | — | spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/Knife4jConfiguration.java:157 |
| `knife4jServiceInfoContributor` | `ServiceInfoContributor` | Knife4jConfiguration | — | spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/Knife4jConfiguration.java:203 |
| `springDocConfigProperties` | `SpringDocConfigProperties` | SpringDocConfigPropertiesConfiguration | `@ConditionalOnMissingBean(SpringDocConfigProperties.class)` | spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/SpringDocConfigPropertiesConfiguration.java:30 |

共 **4** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
