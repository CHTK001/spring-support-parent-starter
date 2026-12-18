# spring-support-ai-training-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 1 | `spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainProperties.java:37` |
| `@RestController` | 1 | `spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/controller/TrainController.java:42` |
| `@AutoConfiguration` | 1 | `spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainAutoConfiguration.java:27` |
| `@Service` | 2 | `spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/service/impl/DataServiceImpl.java:23`<br>`spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/service/impl/TrainServiceImpl.java:40` |
| `@Permission` | 5 | `spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/controller/TrainController.java:60` |
| `@EventListener` | 2 | `spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/event/TrainLifecycleEvent.java:13`<br>`spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/service/impl/TrainServiceImpl.java:30` |
| `@ConditionalOnProperty` | 2 | `spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainAutoConfiguration.java:28`<br>`spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainProperties.java:43` |
| `@ConditionalOnMissingBean` | 3 | `spring-support-ai-training-starter/src/main/java/com/chua/starter/ai/training/support/config/TrainAutoConfiguration.java:33` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
