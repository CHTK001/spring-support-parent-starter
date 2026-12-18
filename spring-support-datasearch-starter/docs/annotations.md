# spring-support-datasearch-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 42 | `spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/credit/spi/impl/AbstractApiKeyBalanceQueryProvider.java:23`<br>`spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/credit/spi/impl/AgnesCreditQueryProvider.java:29`<br>`spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/credit/spi/impl/AiHubMixCreditQueryProvider.java:19` |
| `@RestController` | 6 | `spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/ExchangeRateV2Controller.java:37`<br>`spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/HolidayV2Controller.java:39`<br>`spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/IpLookupV2Controller.java:33` |
| `@AutoConfiguration` | 1 | `spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:42` |
| `@Component` | 1 | `spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/provider/limit/ProviderLimitMechanism.java:10` |
| `@Service` | 5 | `spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/service/impl/ExchangeRateDataServiceImpl.java:54`<br>`spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/service/impl/HolidayDataServiceImpl.java:31`<br>`spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/service/impl/IpLookupDataServiceImpl.java:33` |
| `@ComponentScan` | 1 | `spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:29` |
| `@TokenForIgnore` | 7 | `spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/ExchangeRateV2Controller.java:62`<br>`spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/HolidayV2Controller.java:57`<br>`spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/controller/IpLookupV2Controller.java:51` |
| `@ConditionalOnProperty` | 1 | `spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:44` |
| `@ConditionalOnMissingBean` | 11 | `spring-support-datasearch-starter/src/main/java/com/chua/starter/datasearch/configuration/DataSearchServiceConfiguration.java:59` |

## 使用流程（按注解）

### `@Spi` 扩展点

1. 实现接口并在类上加 `@Spi("别名")`。
2. 在 `src/main/resources/META-INF/extensions/<接口全限定名>` 登记：`别名=实现类FQN`（或裸 FQN）。
3. 消费方用 `ServiceProvider.of(接口).getExtension("别名")` 取用；有构造参数时用 `getNewExtension("别名", args...)`。
4. 未登记索引的实现不会被发现（同包实现可被同包扫描发现）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
