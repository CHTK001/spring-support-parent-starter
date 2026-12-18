# spring-support-job-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 7 | `spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/cache/NoopScanCache.java:24`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/store/MysqlLeaderElectionResolver.java:30`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/redis/RedisLeaderElectionResolver.java:40` |
| `@ConfigurationProperties` | 1 | `spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobProperties.java:75` |
| `@RestController` | 1 | `spring-support-job-starter/src/main/java/com/chua/starter/job/support/manage/JobManageController.java:51` |
| `@Configuration` | 1 | `spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:56` |
| `@AutoConfiguration` | 3 | `spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:33`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/redis/JobRedisAutoConfiguration.java:20`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:72` |
| `@Component` | 1 | `spring-support-job-starter/src/main/java/com/chua/starter/job/support/annotation/Job.java:20` |
| `@Mapper` | 1 | `spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/store/JobMapper.java:16` |
| `@Scheduled` | 13 | `spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:104`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/support/schedule/ScheduledAnnotationScanner.java:42` |
| `@Job` | 22 | `spring-support-job-starter/src/main/java/com/chua/starter/job/support/annotation/Job.java:23`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/support/dispatch/JobSpec.java:8`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/support/execute/JobTaskAdapter.java:27` |
| `@Permission` | 1 | `spring-support-job-starter/src/main/java/com/chua/starter/job/support/manage/JobManageController.java:53` |
| `@ConditionalOnProperty` | 18 | `spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:36`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/redis/JobRedisAutoConfiguration.java:23`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:74` |
| `@ConditionalOnClass` | 5 | `spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:35`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/redis/JobRedisAutoConfiguration.java:22`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:198` |
| `@ConditionalOnMissingBean` | 37 | `spring-support-job-starter/src/main/java/com/chua/starter/job/mybatis/JobMybatisAutoConfiguration.java:65`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/redis/JobRedisAutoConfiguration.java:34`<br>`spring-support-job-starter/src/main/java/com/chua/starter/job/support/JobAutoConfiguration.java:93` |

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
