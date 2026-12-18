# spring-support-tunnel-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@ConfigurationProperties` | 1 | `spring-support-tunnel-starter/src/main/java/com/chua/starter/tunnel/properties/TunnelProperties.java:35` |
| `@RestController` | 2 | `spring-support-tunnel-starter/src/main/java/com/chua/starter/tunnel/support/TunnelController.java:44`<br>`spring-support-tunnel-starter/src/main/java/com/chua/starter/tunnel/TunnelAutoConfiguration.java:125` |
| `@Configuration` | 1 | `spring-support-tunnel-starter/src/main/java/com/chua/starter/tunnel/TunnelAutoConfiguration.java:116` |
| `@AutoConfiguration` | 1 | `spring-support-tunnel-starter/src/main/java/com/chua/starter/tunnel/TunnelAutoConfiguration.java:40` |
| `@EventListener` | 1 | `spring-support-tunnel-starter/src/main/java/com/chua/starter/tunnel/support/TunnelService.java:557` |
| `@ConditionalOnProperty` | 1 | `spring-support-tunnel-starter/src/main/java/com/chua/starter/tunnel/TunnelAutoConfiguration.java:41` |
| `@ConditionalOnClass` | 1 | `spring-support-tunnel-starter/src/main/java/com/chua/starter/tunnel/TunnelAutoConfiguration.java:118` |
| `@ConditionalOnMissingBean` | 2 | `spring-support-tunnel-starter/src/main/java/com/chua/starter/tunnel/TunnelAutoConfiguration.java:56` |

## 使用流程（按注解）

### `@ConfigurationProperties` 配置绑定

1. 前缀见 `docs/configuration.md`。
2. 在 `application.yml` 写同前缀键；字段名按 kebab-case 绑定。
3. 宿主需 `@EnableConfigurationProperties` 或 `@ConfigurationPropertiesScan` 注册该属性类（本模块已用 `@AutoConfiguration` 登记时由自动配置完成）。

### `@RestController` / `@RequestMapping`

1. 控制器自动扫描需宿主组件扫描到本模块包，或经本模块 `@AutoConfiguration` 的 `@ComponentScan` 注册。
2. 路由基础路径见 `docs/architecture.md` 的控制器表；鉴权用 `@Permission` / `@TokenForIgnore` 二选一，不留裸端点。

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
