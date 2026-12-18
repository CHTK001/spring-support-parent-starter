# spring-support-datalake-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `jdbcPipelineManager` | `PipelineManager` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:69 |
| `datalakeServer` | `DatalakeServer` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:88 |
| `datalakeServiceLookup` | `ServiceLookup` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:158 |
| `datalakeServerLifecycle` | `SmartLifecycle` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:175 |
| `httpInboundCollector` | `HttpInboundCollector` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:188 |
| `dlServiceStore` | `DlServiceStore` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:202 |
| `dlServiceRuntime` | `DlServiceRuntime` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:217 |
| `datalakeTravelSinkWiring` | `TravelSinkWiring` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:241 |
| `dlServiceController` | `DlServiceController` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:280 |
| `datalakeManageController` | `DatalakeManageController` | DatalakeManageAutoConfiguration | — | spring-support-datalake-starter/src/main/java/com/chua/starter/datalake/configuration/DatalakeManageAutoConfiguration.java:300 |

共 **10** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
