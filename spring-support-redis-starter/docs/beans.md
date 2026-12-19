# spring-support-redis-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法自动抽取（2026-12-18）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `systemCacheManager600` | `CacheManager` | CacheConfiguration | — | spring-support-redis-starter/src/main/java/com/chua/starter/redis/support/CacheConfiguration.java:37 |
| `systemCacheManager30` | `CacheManager` | CacheConfiguration | — | spring-support-redis-starter/src/main/java/com/chua/starter/redis/support/CacheConfiguration.java:47 |
| `systemCacheManager10` | `CacheManager` | CacheConfiguration | — | spring-support-redis-starter/src/main/java/com/chua/starter/redis/support/CacheConfiguration.java:57 |
| `systemCacheManager60` | `CacheManager` | CacheConfiguration | — | spring-support-redis-starter/src/main/java/com/chua/starter/redis/support/CacheConfiguration.java:67 |
| `systemCacheManager` | `CacheManager` | CacheConfiguration | — | spring-support-redis-starter/src/main/java/com/chua/starter/redis/support/CacheConfiguration.java:77 |
| `systemCacheManagerAlways` | `CacheManager` | CacheConfiguration | — | spring-support-redis-starter/src/main/java/com/chua/starter/redis/support/CacheConfiguration.java:87 |
| `redis86400CacheManager` | `CacheManager` | CacheConfiguration | — | spring-support-redis-starter/src/main/java/com/chua/starter/redis/support/CacheConfiguration.java:97 |
| `redisCacheManager` | `CacheManager` | RedisCacheManagerConfiguration | `@ConditionalOnMissingBean(name = CacheProperties.REDIS_BEAN_NAME)`<br>`@ConditionalOnBean(RedisConnectionFactory.class)` | spring-support-redis-starter/src/main/java/com/chua/starter/redis/support/RedisCacheManagerConfiguration.java:58 |

共 **8** 个 `@Bean`。宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
