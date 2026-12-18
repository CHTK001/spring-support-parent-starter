# spring-support-common-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 29 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/hotupdate/HotUpdateConfigParser.java:10`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/hotupdate/HotUpdateLoaderInitializer.java:10`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/hotupdate/HotUpdateRefresher.java:16` |
| `@ConfigurationProperties` | 20 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/actuator/ActuatorProperties.java:32`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/cors/ApiCorsProperties.java:34`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/cors/ApiSecurityHeaderFilter.java:112` |
| `@RestController` | 6 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/annotations/ApiPlatform.java:40`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/codec/CodecCapabilityController.java:34`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/feature/ApiFeatureController.java:25` |
| `@Configuration` | 15 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/codec/CodecCapabilityAutoConfiguration.java:16`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/cors/ApiCorsConfiguration.java:43`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/feature/ApiFeatureConfiguration.java:41` |
| `@AutoConfiguration` | 2 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/codec/CodecCapabilityAutoConfiguration.java:17`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:45` |
| `@Component` | 2 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/feature/ApiFeatureManager.java:27`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/strategy/template/IdempotentTemplate.java:22` |
| `@Service` | 1 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/service/impl/IptablesServiceImpl.java:21` |
| `@ComponentScan` | 2 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/permission/PermissionControlConfiguration.java:17`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/CommonConfiguration.java:37` |
| `@Permission` | 19 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/annotations/Permission.java:23`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/permission/PermissionControlConfiguration.java:18`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/permission/PermissionControlInterceptor.java:77` |
| `@TokenForIgnore` | 1 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/annotations/Permission.java:58` |
| `@ConditionalOnProperty` | 25 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/actuator/ActuatorConfiguration.java:42`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/codec/CodecCapabilityAutoConfiguration.java:19`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/configuration/ApiConfiguration.java:128` |
| `@ConditionalOnClass` | 7 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/codec/CodecCapabilityAutoConfiguration.java:18`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:40`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/response/DataAccessExceptionAdvice.java:34` |
| `@ConditionalOnMissingBean` | 50 | `spring-support-common-starter/src/main/java/com/chua/starter/common/support/actuator/ActuatorConfiguration.java:84`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/codec/CodecCapabilityAutoConfiguration.java:28`<br>`spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/configuration/ApiConfiguration.java:127` |

## 使用流程（按注解）

### `@Spi` 扩展点

1. 实现接口并在类上加 `@Spi("别名")`。
2. 在 `src/main/resources/META-INF/extensions/<接口全限定名>` 登记：`别名=实现类FQN`（或裸 FQN）。
3. 消费方用 `ServiceProvider.of(接口).getExtension("别名")` 取用；有构造参数时用 `getNewExtension("别名", args...)`。
4. 未登记索引的实现不会被发现（同包实现可被同包扫描发现）。

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
