# spring-support-oauth-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `authService` | `AuthService` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:85 |
| `permissionProxyFactoryBean` | `PermissionInterceptor` | AuthClientConfiguration | `@ConditionalOnMissingBean` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:103 |
| `oauthExceptionAdvice` | `OauthExceptionAdvice` | AuthClientConfiguration | `@ConditionalOnMissingBean` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:122 |
| `tokenForTypeInterceptor` | `TokenForTypeInterceptor` | AuthClientConfiguration | `@ConditionalOnMissingBean` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:136 |
| `tempProvider` | `UserStatisticProvider` | AuthClientConfiguration | `@ConditionalOnProperty(name = "plugin.oauth.temp.open", havingValue = "true", matchIfMissing = false)` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:153 |
| `authFilterFilterRegistrationBean` | `FilterRegistrationBean<AuthFilter>` | AuthClientConfiguration | `@ConditionalOnMissingClass("com.chua.starter.oauth.server.support.SsoServer")`<br>`@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:180 |
| `authFilter` | `AuthFilter` | AuthClientConfiguration | `@ConditionalOnMissingClass("com.chua.starter.oauth.server.support.SsoServer")`<br>`@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:222 |
| `oauthPolicyModule` | `PolicyModule` | AuthClientConfiguration | `@ConditionalOnMissingBean(OauthPolicyModule.class)` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:242 |
| `rateLimitFilterRegistrationBean` | `FilterRegistrationBean<RateLimitFilter>` | AuthClientConfiguration | `@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:258 |
| `webRequest` | `WebRequest` | AuthClientConfiguration | `@ConditionalOnMissingBean(WebRequest.class)` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:357 |
| `whitelistFileWatcher` | `WhitelistFileWatcher` | AuthClientConfiguration | `@ConditionalOnMissingBean` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:380 |
| `aiAppKeySupport` | `AiAppKeySupport` | AuthClientConfiguration | `@ConditionalOnProperty(prefix = "plugin.oauth.ai-app-key", name = "enabled", havingValue = "true")`<br>`@ConditionalOnMissingBean` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:409 |
| `authClientServiceInfoContributor` | `ServiceInfoContributor` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:420 |
| `authFilterBypass` | `AuthFilter` | AuthFilterBypassConfiguration | `@ConditionalOnMissingBean(AuthFilter.class)` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthFilterBypassConfiguration.java:38 |
| `authFilterBypassRegistration` | `FilterRegistrationBean<AuthFilter>` | AuthFilterBypassConfiguration | `@ConditionalOnMissingBean(name = "authFilterFilterRegistrationBean")` | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthFilterBypassConfiguration.java:64 |
| `akSkRequestInterceptor` | `AkSkRequestInterceptor` | AkSkClientAutoConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/signature/AkSkClientAutoConfiguration.java:31 |

共 **16** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
