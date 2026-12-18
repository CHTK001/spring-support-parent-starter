# spring-support-cache-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 1 | `spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheProperties.java:63` |
| `@Configuration` | 1 | `spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:30` |
| `@Component` | 1 | `spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/TenantIdProvider.java:13` |
| `@ConditionalOnProperty` | 3 | `spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:47` |
| `@ConditionalOnClass` | 1 | `spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:46` |
| `@ConditionalOnMissingBean` | 6 | `spring-support-cache-starter/src/main/java/com/chua/starter/common/support/cache/CacheConfiguration.java:45` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
