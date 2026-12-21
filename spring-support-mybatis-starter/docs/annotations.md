# spring-support-mybatis-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-21）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 1 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/plugin/PluginMyBatisMapperRegistryImpl.java:35` |
| `@Audit` | 1 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/annotations/Audit.java:15` |
| `@ConfigurationProperties` | 4 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/properties/MybatisPlusDataScopeProperties.java`<br>`spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/properties/MybatisPlusProperties.java`<br>`spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/properties/MybatisSlowSqlProperties.java`<br>`spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/properties/MybatisAuditProperties.java` |
| `@AutoConfiguration` | 1 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/datasource/MybatisDatasourceAutoConfiguration.java:19` |
| `@Component` | 3 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/logger/SysLoggerPointcutAdvisor.java:44`<br>`spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/plugin/PluginMyBatisEventListener.java:31`<br>`spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/utils/SqlExecutor.java:18` |
| `@MapperScan` | 1 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/MybatisMapperFactoryPostProcessor.java:18` |
| `@WebEndpoint` | 2 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/endpoint/MapperXmlEndpoint.java:48`<br>`spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/endpoint/MybatisEndpoint.java:24` |
| `@EventListener` | 3 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/event/MybatisSlowSqlEvent.java:10`<br>`spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/plugin/PluginMyBatisEventListener.java:61` |
| `@ConditionalOnProperty` | 3 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/MybatisPlusConfiguration.java` |
| `@ConditionalOnMissingBean` | 14 | `spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/datasource/MybatisDatasourceAutoConfiguration.java:33`<br>`spring-support-mybatis-starter/src/main/java/com/chua/starter/mybatis/MybatisPlusConfiguration.java:131` |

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

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。

### `@Audit` Mapper 审计

1. 在 Mapper 类型或方法上添加 `@Audit`。
2. `enabled=false` 关闭当前标注项；`force=true` 强制当前标注项参与审计；`exclude=true` 强制排除当前标注项。
3. `MybatisAuditInterceptor` 在 Executor 的 `update`、`query`、`queryCursor` 完成后发布 `MybatisAuditEvent`。
4. 事件包含 mapped statement、命令类型、结果计数、耗时、成功状态、异常类型、描述、traceId 和当前逻辑数据源名，不包含 SQL 或参数；宿主使用 `@EventListener` 自行处理。`dataSource` 没有显式命名路由时为空字符串。
