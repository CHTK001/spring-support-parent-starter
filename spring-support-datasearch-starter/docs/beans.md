# spring-support-datasearch-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `weatherDataService` | `WeatherDataService` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:58 |
| `typhoonDataService` | `TyphoonDataService` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:69 |
| `exchangeRateDataService` | `ExchangeRateDataService` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:80 |
| `holidayDataService` | `HolidayDataService` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:91 |
| `ipLookupDataService` | `IpLookupDataService` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:102 |
| `weatherV2Controller` | `WeatherV2Controller` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:114 |
| `locationV2Controller` | `LocationV2Controller` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:126 |
| `typhoonV2Controller` | `TyphoonV2Controller` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:138 |
| `exchangeRateV2Controller` | `ExchangeRateV2Controller` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:150 |
| `holidayV2Controller` | `HolidayV2Controller` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:163 |
| `ipLookupV2Controller` | `IpLookupV2Controller` | DataSearchServiceConfiguration | `@ConditionalOnMissingBean` | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:175 |

共 **11** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
