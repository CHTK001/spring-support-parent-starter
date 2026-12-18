# spring-support-socket-starter · 注解说明与使用流程

> 从源码自动统计（2026-12-18）：只列本模块实际出现的注解。

| 注解 | 次数 | 示例位置 |
| --- | --- | --- |
| `@Spi` | 3 | `spring-support-socket-starter/src/main/java/com/chua/socket/support/ndjson/NdjsonSocketProvider.java:27`<br>`spring-support-socket-starter/src/main/java/com/chua/socket/support/push/SocketBeanMessagePush.java:50`<br>`spring-support-socket-starter/src/main/java/com/chua/socket/support/spi/SocketProvider.java:18` |
| `@ConfigurationProperties` | 1 | `spring-support-socket-starter/src/main/java/com/chua/socket/support/properties/SocketProperties.java:56` |
| `@RestController` | 1 | `spring-support-socket-starter/src/main/java/com/chua/socket/support/ndjson/NdjsonSocketController.java:29` |
| `@AutoConfiguration` | 2 | `spring-support-socket-starter/src/main/java/com/chua/socket/support/ndjson/NdjsonSocketAutoConfiguration.java:33`<br>`spring-support-socket-starter/src/main/java/com/chua/starter/socket/discovery/SocketDiscoveryAutoConfiguration.java:12` |
| `@Component` | 3 | `spring-support-socket-starter/src/main/java/com/chua/socket/support/bridge/SocketOsgiLogBridge.java:33`<br>`spring-support-socket-starter/src/main/java/com/chua/socket/support/bridge/SocketOsgiStateBridge.java:34`<br>`spring-support-socket-starter/src/main/java/com/chua/socket/support/bridge/SocketPolicyChangeBridge.java:31` |
| `@ComponentScan` | 1 | `spring-support-socket-starter/src/main/java/com/chua/socket/support/configuration/SocketConfiguration.java:37` |
| `@EventListener` | 5 | `spring-support-socket-starter/src/main/java/com/chua/socket/support/bridge/SocketOsgiLogBridge.java:62`<br>`spring-support-socket-starter/src/main/java/com/chua/socket/support/bridge/SocketOsgiStateBridge.java:63`<br>`spring-support-socket-starter/src/main/java/com/chua/socket/support/bridge/SocketPolicyChangeBridge.java:60` |
| `@Import` | 1 | `spring-support-socket-starter/src/main/java/com/chua/starter/socket/discovery/SocketDiscoveryAutoConfiguration.java:13` |
| `@ConditionalOnProperty` | 4 | `spring-support-socket-starter/src/main/java/com/chua/socket/support/configuration/SocketConfiguration.java:50`<br>`spring-support-socket-starter/src/main/java/com/chua/socket/support/ndjson/NdjsonSocketAutoConfiguration.java:44` |
| `@ConditionalOnMissingBean` | 1 | `spring-support-socket-starter/src/main/java/com/chua/socket/support/configuration/SocketConfiguration.java:49` |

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

> 若本模块使用 `@AutoConfiguration`，其类必须同时登记在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`（文件名本身就是契约，写错整份文件不被读取）。
