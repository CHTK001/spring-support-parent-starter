# spring-support-oauth-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 15 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/credential/CredentialProvider.java:9`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/credential/PasswordCredentialProvider.java:16`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/credential/VerifiedCodeCredentialProvider.java:22` |
| `@ConfigurationProperties` | 2 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/properties/AuthClientProperties.java:102`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/signature/AkSkClientProperties.java:16` |
| `@RestController` | 3 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/controller/OAuthWhitelistController.java:30`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/provider/LocalLoginPageProvider.java:50`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/provider/UserStatisticProvider.java:55` |
| `@Configuration` | 2 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:61`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthFilterBypassConfiguration.java:27` |
| `@AutoConfiguration` | 1 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/signature/AkSkClientAutoConfiguration.java:19` |
| `@Component` | 2 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/WhitelistFileWatcher.java:51`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/logger/UserLoggerPointcutAdvisor.java:42` |
| `@Permission` | 12 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/controller/OAuthWhitelistController.java:60`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/execute/AuthSessionUtils.java:266`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/filter/AuthFilter.java:166` |
| `@TokenForIgnore` | 2 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/web/WebRequest.java:194` |
| `@ConditionalOnProperty` | 6 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:60`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/provider/LocalLoginPageProvider.java:53`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/provider/UserStatisticProvider.java:59` |
| `@ConditionalOnClass` | 1 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/signature/AkSkClientAutoConfiguration.java:20` |
| `@ConditionalOnMissingBean` | 9 | `spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:104`<br>`spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthFilterBypassConfiguration.java:39` |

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
