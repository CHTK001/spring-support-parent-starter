# spring-support-collect-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 9 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/engine/CollectExecutorRegistry.java:22`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/engine/CollectFunctionRegistry.java:46`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/engine/executor/CollectProcessExecutor.java:362` |
| `@ConfigurationProperties` | 2 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/properties/CollectProperties.java:58` |
| `@RestController` | 14 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectAlertRuleController.java:29`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectCategoryController.java:30`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectDatasourceController.java:34` |
| `@Configuration` | 1 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/StaticResourceMimeConfiguration.java:26` |
| `@AutoConfiguration` | 3 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/CollectAutoConfiguration.java:47`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/CollectScheduleConfiguration.java:18`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collectjob/CollectJobAutoConfiguration.java:21` |
| `@Component` | 40 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/engine/CollectEngine.java:57`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/engine/CollectExecutionAdmission.java:18`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/engine/CollectExecutorRegistry.java:29` |
| `@Service` | 14 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/service/impl/CollectAlertRuleServiceImpl.java:17`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/service/impl/CollectCategoryServiceImpl.java:29`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/service/impl/CollectDatasourceServiceImpl.java:35` |
| `@Mapper` | 13 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/mapper/CollectAlertRuleMapper.java:13`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/mapper/CollectCategoryMapper.java:13`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/mapper/CollectDatasourceMapper.java:13` |
| `@MapperScan` | 2 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/CollectAutoConfiguration.java:37` |
| `@ComponentScan` | 3 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/CollectAutoConfiguration.java:37` |
| `@Job` | 1 | `spring-support-collect-starter/src/main/java/com/chua/starter/collectjob/CollectSelfCheckJob.java:60` |
| `@Transactional` | 30 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/service/impl/CollectCategoryServiceImpl.java:82`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/service/impl/CollectDatasourceServiceImpl.java:100`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/service/impl/CollectFieldServiceImpl.java:69` |
| `@Import` | 1 | `spring-support-collect-starter/src/main/java/com/chua/starter/collectjob/CollectJobAutoConfiguration.java:24` |
| `@ConditionalOnProperty` | 29 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/CollectAutoConfiguration.java:48`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectAlertRuleController.java:32`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/controller/CollectCategoryController.java:33` |
| `@ConditionalOnClass` | 6 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/engine/executor/CollectAgentCatalog.java:29`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/engine/executor/CollectAgentExecutor.java:45`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/engine/executor/CollectAiExecutor.java:32` |
| `@ConditionalOnMissingBean` | 3 | `spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/CollectAutoConfiguration.java:80`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collect/configuration/CollectScheduleConfiguration.java:27`<br>`spring-support-collect-starter/src/main/java/com/chua/starter/collectjob/CollectJobAutoConfiguration.java:33` |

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

### `@Job` 调度任务

1. 类实现 `JobHandler`（或对应契约）并加 `@Job(name = "...")`。
2. 由 `spring-support-job-starter` 扫描注册，经 asynctask 底座执行；`plugin.job.*` 控制选主与并发。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
