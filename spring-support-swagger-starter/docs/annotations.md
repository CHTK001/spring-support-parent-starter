# spring-support-swagger-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 2 | `spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/export/SwaggerExportProperties.java:27`<br>`spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/Knife4jProperties.java:43` |
| `@RestController` | 1 | `spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/export/SwaggerExportController.java:37` |
| `@Configuration` | 4 | `spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/export/SwaggerExportAutoConfiguration.java:16`<br>`spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/Knife4jConfiguration.java:61`<br>`spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/SpringDocConfigPropertiesConfiguration.java:21` |
| `@Component` | 1 | `spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/export/SwaggerExportRunner.java:23` |
| `@Import` | 1 | `spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/Knife4jConfiguration.java:63` |
| `@ConditionalOnProperty` | 4 | `spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/export/SwaggerExportController.java:39`<br>`spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/export/SwaggerExportProperties.java:34`<br>`spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/export/SwaggerExportRunner.java:25` |
| `@ConditionalOnClass` | 4 | `spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/export/SwaggerExportAutoConfiguration.java:18`<br>`spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/Knife4jConfiguration.java:62`<br>`spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/Knife4jWebMvcConfigurer.java:55` |
| `@ConditionalOnMissingBean` | 1 | `spring-support-swagger-starter/src/main/java/com/chua/starter/swagger/support/SpringDocConfigPropertiesConfiguration.java:32` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
