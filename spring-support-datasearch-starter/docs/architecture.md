# spring-support-datasearch-starter · 架构与使用流程

> 由源码与 pom 自动抽取（2026-12-18 快照）：Java 126 个文件；打包方式 `jar`。生成器 `ops/gen-module-arch-docs.mjs`，重跑即可刷新。

## 1. 分层与文件分布

```mermaid
graph TD
  L_Controller["Controller · 6"]
  L_Service["Service · 5"]
  L_ServiceImpl["ServiceImpl · 5"]
  L_Configuration["Configuration · 1"]
  L_Endpoint["Endpoint · 1"]
  L_Provider["Provider · 56"]
  L_Controller -.-> L_Service
  L_Service -.-> L_ServiceImpl
  L_ServiceImpl -.-> L_Configuration
  L_Configuration -.-> L_Endpoint
  L_Endpoint -.-> L_Provider
```

| 层 | 文件数 |
| --- | --- |
| Controller | 6 |
| Service | 5 |
| ServiceImpl | 5 |
| Configuration | 1 |
| Endpoint | 1 |
| Provider | 56 |

## 2. 包结构（Top 12）

```mermaid
graph LR
  P_com_chua_starter_datasearch_credit["com.chua.starter.datasearch.credit · 52"]
  P_com_chua_starter_datasearch_provider["com.chua.starter.datasearch.provider · 48"]
  P_com_chua_starter_datasearch_service["com.chua.starter.datasearch.service · 10"]
  P_com_chua_starter_datasearch_pojo["com.chua.starter.datasearch.pojo · 7"]
  P_com_chua_starter_datasearch_controller["com.chua.starter.datasearch.controller · 6"]
  P_com_chua_starter_datasearch_configuration["com.chua.starter.datasearch.configuration · 1"]
  P_com_chua_starter_datasearch_query["com.chua.starter.datasearch.query · 1"]
  P_com_chua_starter_datasearch_support["com.chua.starter.datasearch.support · 1"]
```

## 3. 入口与使用流程


| 控制器 | 基础路径 | 路由数 | 文件 |
| --- | --- | --- | --- |
| ExchangeRateV2Controller | `/v2/exchange-rate` | 1 | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/ExchangeRateV2Controller.java |
| HolidayV2Controller | `/v2/holiday` | 1 | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/HolidayV2Controller.java |
| IpLookupV2Controller | `/v2/ip` | 1 | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/IpLookupV2Controller.java |
| LocationV2Controller | `/v2/location` | 1 | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/LocationV2Controller.java |
| TyphoonV2Controller | `/v2/typhoon` | 2 | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/TyphoonV2Controller.java |
| WeatherV2Controller | `/v2/weather` | 1 | spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/WeatherV2Controller.java |

**自动配置登记**（`META-INF/spring/...AutoConfiguration.imports`）：

- `com.chua.starter.datasearch.configuration.DataSearchServiceConfiguration`

**SPI 索引**（`META-INF/extensions` / `services`）：

| 类型 | 接口 | 条目数 | 文件 |
| --- | --- | --- | --- |
| services | `com.chua.starter.datasearch.credit.spi.CreditQueryProvider` | 39 | spring-support-datasearch-starter/src/main/resources/META-INF/services/com.chua.starter.datasearch.credit.spi.CreditQueryProvider |
| services | `com.chua.starter.datasearch.provider.limit.ProviderLimitMechanism` | 3 | spring-support-datasearch-starter/src/main/resources/META-INF/services/com.chua.starter.datasearch.provider.limit.ProviderLimitMechanism |
| services | `com.chua.starter.datasearch.provider.spi.ProviderCapabilityProvider` | 1 | spring-support-datasearch-starter/src/main/resources/META-INF/services/com.chua.starter.datasearch.provider.spi.ProviderCapabilityProvider |
| services | `com.chua.starter.datasearch.provider.spi.ProviderLimitProvider` | 1 | spring-support-datasearch-starter/src/main/resources/META-INF/services/com.chua.starter.datasearch.provider.spi.ProviderLimitProvider |
| services | `com.chua.starter.datasearch.provider.spi.ProviderModelCatalogProvider` | 2 | spring-support-datasearch-starter/src/main/resources/META-INF/services/com.chua.starter.datasearch.provider.spi.ProviderModelCatalogProvider |
| services | `com.chua.starter.datasearch.provider.spi.ProviderModelMetricsProvider` | 1 | spring-support-datasearch-starter/src/main/resources/META-INF/services/com.chua.starter.datasearch.provider.spi.ProviderModelMetricsProvider |
| services | `com.chua.starter.datasearch.provider.spi.ProviderPricingProvider` | 3 | spring-support-datasearch-starter/src/main/resources/META-INF/services/com.chua.starter.datasearch.provider.spi.ProviderPricingProvider |
| services | `com.chua.starter.datasearch.provider.spi.ProviderRegistryProvider` | 1 | spring-support-datasearch-starter/src/main/resources/META-INF/services/com.chua.starter.datasearch.provider.spi.ProviderRegistryProvider |

## 4. 使用方式

1. 在消费方 `pom.xml` 引入本模块（部署壳或业务模块，按 R7 归属判断）。
2. 需要开关的能力，按 `docs/configuration.md` 在 `application.yml` 配置 `plugin.*`；无配置项时按默认行为装配。
3. 扩展点：实现 `docs/annotations.md` 列出的 SPI 接口并在 `META-INF/extensions/<接口FQN>` 登记，或按注解约定（`@Spi` / `@Job` / `@AsyncTaskHandler` 等）标注实现。
4. 装配后按上方「入口」处的控制器 / 启动类 / SPI 索引验证；`docs/beans.md` 列出所有 `@Bean`，便于排查条件装配。
