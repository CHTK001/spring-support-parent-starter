# spring-support-oauth-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `authService` | `AuthService` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:85 |
| `permissionProxyFactoryBean` | `PermissionInterceptor` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:103 |
| `oauthExceptionAdvice` | `OauthExceptionAdvice` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:122 |
| `tokenForTypeInterceptor` | `TokenForTypeInterceptor` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:136 |
| `tempProvider` | `UserStatisticProvider` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:153 |
| `authFilterFilterRegistrationBean` | `FilterRegistrationBean<AuthFilter>` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:180 |
| `authFilter` | `AuthFilter` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:222 |
| `oauthPolicyModule` | `PolicyModule` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:242 |
| `rateLimitFilterRegistrationBean` | `FilterRegistrationBean<RateLimitFilter>` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:258 |
| `webRequest` | `WebRequest` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:357 |
| `whitelistFileWatcher` | `WhitelistFileWatcher` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:380 |
| `aiAppKeySupport` | `AiAppKeySupport` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:409 |
| `authClientServiceInfoContributor` | `ServiceInfoContributor` | AuthClientConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthClientConfiguration.java:420 |
| `authFilterBypass` | `AuthFilter` | AuthFilterBypassConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthFilterBypassConfiguration.java:38 |
| `authFilterBypassRegistration` | `FilterRegistrationBean<AuthFilter>` | AuthFilterBypassConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/configuration/AuthFilterBypassConfiguration.java:64 |
| `akSkRequestInterceptor` | `AkSkRequestInterceptor` | AkSkClientAutoConfiguration | — | spring-support-oauth-starter/src/main/java/com/chua/starter/oauth/client/support/signature/AkSkClientAutoConfiguration.java:31 |

共 **16** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
