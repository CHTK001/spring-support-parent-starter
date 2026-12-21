# spring-support-mybatis-starter · Spring Bean 清单

> 从 `@Configuration` / `@AutoConfiguration` 类中的 `@Bean` 方法核对（2026-12-21）。条件装配的生效判断以宿主环境为准。

| Bean 名称 | 返回类型 | 声明类 | 条件 | 位置 |
| --- | --- | --- | --- | --- |
| `mybatisRoutingCustomizer` | `MybatisRoutingCustomizer` | MybatisDatasourceAutoConfiguration | `@ConditionalOnMissingBean(MybatisRoutingCustomizer.class)` | spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/datasource/MybatisDatasourceAutoConfiguration.java:32 |
| `mybatisAuditInterceptor` | `MybatisAuditInterceptor` | MybatisPlusConfiguration | `@ConditionalOnProperty(plugin.mybatis.audit.enabled=true, matchIfMissing=true)` | spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/MybatisPlusConfiguration.java |

本清单只保留本次新增与已核对的关键 Bean；宿主可用 `ApplicationContext#getBeanNamesForType` 复核实际装配结果。
