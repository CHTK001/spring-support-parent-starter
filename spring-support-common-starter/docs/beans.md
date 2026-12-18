# spring-support-common-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `codecCapabilityController` | `CodecCapabilityController` | CodecCapabilityAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/codec/CodecCapabilityAutoConfiguration.java:27 |
| `apiSecurityHeaderFilterRegistrationBean` | `FilterRegistrationBean<ApiSecurityHeaderFilter>` | ApiCorsConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/cors/ApiCorsConfiguration.java:80 |
| `corsFilterFilterRegistrationBean` | `FilterRegistrationBean<CorsFilter>` | ApiCorsConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/cors/ApiCorsConfiguration.java:96 |
| `apiFeatureManager` | `ApiFeatureManager` | ApiFeatureConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/feature/ApiFeatureConfiguration.java:121 |
| `apiControlInterceptor` | `ApiControlInterceptor` | ApiFeatureConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/feature/ApiFeatureConfiguration.java:142 |
| `permissionControlInterceptor` | `PermissionControlInterceptor` | PermissionControlConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/permission/PermissionControlConfiguration.java:54 |
| `apiAggregateAdvisor` | `ApiAggregateAdvisor` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:56 |
| `aggregatePolicyModule` | `AggregatePolicyModule` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:68 |
| `grayPolicyModule` | `GrayPolicyModule` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:80 |
| `policyStore` | `PolicyStore` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:130 |
| `policyAuditStore` | `PolicyAuditStore` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:155 |
| `memoryPolicyStore` | `PolicyStore` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:169 |
| `timeWindowFilter` | `TimeWindowFilter` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:182 |
| `policyTimeWindowFilterRegistration` | `FilterRegistrationBean<TimeWindowFilter>` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:197 |
| `timeWindowPolicyModule` | `TimeWindowPolicyModule` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:215 |
| `policyController` | `PolicyController` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:228 |
| `policyCenter` | `PolicyCenter` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:241 |
| `pathTraversalFilter` | `PathTraversalFilter` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:258 |
| `policyPathTraversalFilterRegistration` | `FilterRegistrationBean<PathTraversalFilter>` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:270 |
| `corsPolicyModule` | `CorsPolicyModule` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:288 |
| `codecPolicyModule` | `CodecPolicyModule` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:299 |
| `noncePolicyModule` | `NoncePolicyModule` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:310 |
| `pathPolicyModule` | `PathPolicyModule` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:322 |
| `policyCenterRegistrar` | `PolicyCenterRegistrar` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:335 |
| `policyFileWatcher` | `Thread` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:358 |
| `hotUpdateFlow` | `com.chua.starter.common.support.api.hotupdate.HotUpdateFlow` | PolicyAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/policy/PolicyAutoConfiguration.java:397 |
| `botSniffFilter` | `BotSniffFilter` | BotSniffAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/sniff/BotSniffAutoConfiguration.java:50 |
| `botSniffPolicyModule` | `com.chua.starter.common.support.api.policy.modules.BotSniffPolicyModule` | BotSniffAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/sniff/BotSniffAutoConfiguration.java:63 |
| `botSniffFilterRegistration` | `FilterRegistrationBean<BotSniffFilter>` | BotSniffAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/api/sniff/BotSniffAutoConfiguration.java:76 |
| `captchaProvider` | `CaptchaProvider` | CaptchaConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/CaptchaConfiguration.java:35 |
| `captchaSetting` | `CaptchaSetting` | ExternalCaptchaConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/ExternalCaptchaConfiguration.java:43 |
| `yesCaptchaParser` | `CaptchaParser` | ExternalCaptchaConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/ExternalCaptchaConfiguration.java:58 |
| `captchaRunParser` | `CaptchaParser` | ExternalCaptchaConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/ExternalCaptchaConfiguration.java:77 |
| `globalSettingFactory` | `GlobalSettingFactory` | GlobalEnvironmentConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/GlobalEnvironmentConfiguration.java:27 |
| `captchaCodeStore` | `CaptchaCodeStore` | LoginVerificationConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/LoginVerificationConfiguration.java:38 |
| `captchaIssuer` | `CaptchaIssuer` | LoginVerificationConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/LoginVerificationConfiguration.java:51 |
| `loginVerificationService` | `LoginVerificationService` | LoginVerificationConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/LoginVerificationConfiguration.java:64 |
| `requestFingerprintFilter` | `Filter` | RequestFingerprintAutoConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/security/RequestFingerprintAutoConfiguration.java:62 |
| `thirdPartyCaptchaService` | `ThirdPartyCaptchaService` | ThirdPartyCaptchaConfiguration | — | spring-support-common-starter/src/main/java/com/chua/starter/common/support/configuration/ThirdPartyCaptchaConfiguration.java:37 |

共 **39** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
