# spring-support-cache-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `caffeineCacheManager` | `CacheManager` | CacheConfiguration | `@ConditionalOnMissingBean(name = CacheProperties.CAFFEINE_BEAN_NAME)`<br>`@ConditionalOnClass(Caffeine.class)`<br>`@ConditionalOnProperty(prefix = CacheProperties.PRE, name = "enabled", havingValue = "true", matchIfMissing = true)` | spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:44 |
| `multiLevelCacheManager` | `MultiLevelCacheManager` | CacheConfiguration | `@ConditionalOnMissingBean(name = CACHE_MANAGER_FOR_MULTI)`<br>`@ConditionalOnProperty(prefix = CacheProperties.PRE, name = "enabled", havingValue = "true", matchIfMissing = true)` | spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:87 |
| `tenantedKeyGenerator` | `TenantedKeyGenerator` | CacheConfiguration | `@ConditionalOnMissingBean(name = "tenantedKeyGenerator")` | spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:108 |
| `customTenantedKeyGenerator` | `org.springframework.cache.interceptor.KeyGenerator` | CacheConfiguration | `@ConditionalOnMissingBean(name = "customTenantedKeyGenerator")` | spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:127 |
| `cacheCustomAnnotationParser` | `CacheCustomAnnotationParser` | CacheConfiguration | `@ConditionalOnMissingBean(CacheCustomAnnotationParser.class)` | spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:140 |
| `cacheTemplate` | `CacheTemplate` | CacheConfiguration | `@ConditionalOnMissingBean(CacheTemplate.class)`<br>`@ConditionalOnProperty(prefix = CacheProperties.PRE, name = "enabled", havingValue = "true", matchIfMissing = true)` | spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:161 |
| `customCacheOperationSource` | `org.springframework.cache.interceptor.CacheOperationSource` | CacheConfiguration | — | spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:186 |
| `cacheServiceInfoContributor` | `com.chua.starter.common.support.serviceinfo.ServiceInfoContributor` | CacheConfiguration | — | spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:198 |

共 **8** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
