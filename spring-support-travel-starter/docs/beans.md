# spring-support-travel-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `travelTimeRawEngine` | `TimeRawEngine` | TravelAutoConfiguration | `@ConditionalOnMissingBean(TimeRawEngine.class)` | spring-support-travel-starter/src/main/java/com/chua/starter/travel/configuration/TravelAutoConfiguration.java:72 |
| `travelCleanFlow` | `CleanFlow` | TravelAutoConfiguration | `@ConditionalOnMissingBean(CleanFlow.class)` | spring-support-travel-starter/src/main/java/com/chua/starter/travel/configuration/TravelAutoConfiguration.java:120 |
| `travelController` | `TravelController` | TravelAutoConfiguration | `@ConditionalOnMissingBean(TravelController.class)` | spring-support-travel-starter/src/main/java/com/chua/starter/travel/configuration/TravelAutoConfiguration.java:153 |
| `deltaCompatController` | `DeltaCompatController` | TravelAutoConfiguration | `@ConditionalOnMissingBean(DeltaCompatController.class)` | spring-support-travel-starter/src/main/java/com/chua/starter/travel/configuration/TravelAutoConfiguration.java:166 |
| `travelCaptureService` | `TravelCaptureService` | TravelAutoConfiguration | `@ConditionalOnMissingBean(TravelCaptureService.class)` | spring-support-travel-starter/src/main/java/com/chua/starter/travel/configuration/TravelAutoConfiguration.java:178 |
| `travelCaptureController` | `TravelCaptureController` | TravelAutoConfiguration | `@ConditionalOnMissingBean(TravelCaptureController.class)` | spring-support-travel-starter/src/main/java/com/chua/starter/travel/configuration/TravelAutoConfiguration.java:191 |
| `travelAccessWebMvcConfigurer` | `org.springframework.web.servlet.config.annotation.WebMvcConfigurer` | TravelAutoConfiguration | `@ConditionalOnMissingBean(name = "travelAccessWebMvcConfigurer")` | spring-support-travel-starter/src/main/java/com/chua/starter/travel/configuration/TravelAutoConfiguration.java:203 |

共 **7** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
