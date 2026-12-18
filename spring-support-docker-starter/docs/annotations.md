# spring-support-docker-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 1 | `spring-support-docker-starter/src/main/java/com/chua/starter/docker/support/DockerHostContextProperties.java:5` |
| `@RestController` | 3 | `spring-support-docker-starter/src/main/java/com/chua/starter/docker/controller/RegistryController.java:23`<br>`spring-support-docker-starter/src/main/java/com/chua/starter/docker/controller/TemplateController.java:22`<br>`spring-support-docker-starter/src/main/java/com/chua/starter/docker/DockerController.java:25` |
| `@Configuration` | 1 | `spring-support-docker-starter/src/main/java/com/chua/starter/docker/context/DockerWebMvcConfiguration.java:8` |
| `@AutoConfiguration` | 2 | `spring-support-docker-starter/src/main/java/com/chua/starter/docker/config/DockerAutoConfiguration.java:6`<br>`spring-support-docker-starter/src/main/java/com/chua/starter/docker/support/DockerHostContextConfiguration.java:11` |
| `@Component` | 6 | `spring-support-docker-starter/src/main/java/com/chua/starter/docker/context/DockerHostContextCache.java:11`<br>`spring-support-docker-starter/src/main/java/com/chua/starter/docker/context/DockerHostTokenInterceptor.java:21`<br>`spring-support-docker-starter/src/main/java/com/chua/starter/docker/local/LocalDockerExecutor.java:19` |
| `@Service` | 3 | `spring-support-docker-starter/src/main/java/com/chua/starter/docker/DockerServiceImpl.java:53`<br>`spring-support-docker-starter/src/main/java/com/chua/starter/docker/service/RegistryService.java:25`<br>`spring-support-docker-starter/src/main/java/com/chua/starter/docker/service/TemplateService.java:18` |
| `@ComponentScan` | 1 | `spring-support-docker-starter/src/main/java/com/chua/starter/docker/config/DockerAutoConfiguration.java:7` |
| `@EventListener` | 1 | `spring-support-docker-starter/src/main/java/com/chua/starter/docker/local/LocalDockerHostRegistrar.java:22` |
| `@ConditionalOnMissingBean` | 1 | `spring-support-docker-starter/src/main/java/com/chua/starter/docker/support/DockerHostContextConfiguration.java:18` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
