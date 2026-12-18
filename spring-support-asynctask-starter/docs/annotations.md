# spring-support-asynctask-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 2 | `spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskProperties.java:11`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/properties/TaskDistributionProperties.java:43` |
| `@RestController` | 4 | `spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java:36`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskController.java:36`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskSseController.java:43` |
| `@Configuration` | 7 | `spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskAutoConfiguration.java:31`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskBridgeConfiguration.java:17`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java:22` |
| `@Mapper` | 2 | `spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/store/AsyncTaskMapper.java:12`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/mapper/TaskStoreMapper.java:13` |
| `@AsyncTaskHandler` | 3 | `spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskAutoConfiguration.java:23` |
| `@Permission` | 12 | `spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskController.java:150`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/taskdistribution/support/controller/TaskDistributionController.java:188` |
| `@ConditionalOnProperty` | 8 | `spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskAutoConfiguration.java:33`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java:58`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskMybatisConfiguration.java:25` |
| `@ConditionalOnClass` | 6 | `spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskBridgeConfiguration.java:18`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java:56`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskMybatisConfiguration.java:24` |
| `@ConditionalOnMissingBean` | 18 | `spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskAutoConfiguration.java:45`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskConfiguration.java:43`<br>`spring-support-asynctask-starter/src/main/java/com/chua/starter/asynctask/support/AsyncTaskMybatisConfiguration.java:36` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

### `@AsyncTaskHandler` 异步任务

1. 实现 `TaskHandler` 并加 `@AsyncTaskHandler（名称）`。
2. 由 `spring-support-asynctask-starter` 装配；注解标在不相关类型上会启动失败。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
